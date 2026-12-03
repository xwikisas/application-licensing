/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package com.xwiki.licensing.test.ui;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.xwiki.test.ui.TestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Calls the License Issuing API, and the store pages that are services, from the test JVM, with basic authentication.
 *
 * @version $Id$
 */
final class LicensingApiClient
{
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String AUTHORIZATION = "Authorization";

    private static final String CONTENT_TYPE = "Content-Type";

    private final HttpClient httpClient = HttpClient.newHttpClient();

    private final String restURL;

    private final String binURL;

    private final String authorization;

    /**
     * The response of a call.
     */
    static final class Response
    {
        private final HttpResponse<String> httpResponse;

        Response(HttpResponse<String> httpResponse)
        {
            this.httpResponse = httpResponse;
        }

        int getStatus()
        {
            return this.httpResponse.statusCode();
        }

        String getBody()
        {
            return this.httpResponse.body();
        }

        JsonNode getJson() throws Exception
        {
            return JSON.readTree(this.httpResponse.body());
        }

        /**
         * @return the {@code code} of an error response
         */
        String getErrorCode() throws Exception
        {
            return getJson().path("code").asText();
        }

        Optional<String> getHeader(String name)
        {
            return this.httpResponse.headers().firstValue(name);
        }

        @Override
        public String toString()
        {
            return getStatus() + " " + getBody();
        }
    }

    /**
     * @param setup the test utilities, used to get the URL of the instance as the test JVM sees it
     * @param userName the user to authenticate as, {@code null} for guest
     * @param password the password of the user
     */
    LicensingApiClient(TestUtils setup, String userName, String password)
    {
        // The REST URL is the one the test JVM can reach (the other TestUtils URLs are the browser's).
        this.restURL = setup.rest().getBaseURL().replaceAll("/$", "");
        this.binURL = this.restURL.substring(0, this.restURL.length() - "rest".length()) + "bin/";
        this.authorization = userName == null ? null : "Basic " + Base64.getEncoder()
            .encodeToString((userName + ':' + password).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * @param path a path under {@code /rest/licensing}, with its query string
     * @return the response
     */
    Response get(String path) throws Exception
    {
        return send(request(this.restURL + "/licensing" + path).GET());
    }

    /**
     * @param path a path under {@code /rest/licensing}
     * @param body the JSON body
     * @return the response
     */
    Response post(String path, String body) throws Exception
    {
        return send(request(this.restURL + "/licensing" + path).header(CONTENT_TYPE, "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    /**
     * @param body a JSON body
     * @return the response of {@code POST /licensing/licenses}
     */
    Response issue(String body) throws Exception
    {
        return post("/licenses", body);
    }

    /**
     * Gets a wiki page with the {@code get} action.
     *
     * @param pagePath the path of the page under {@code /bin/get/} (e.g. {@code License/API/WebHome})
     * @param parameters the query string parameters
     * @return the response
     */
    Response getPage(String pagePath, Map<String, String> parameters) throws Exception
    {
        return send(request(this.binURL + "get/" + pagePath + '?' + encode(parameters)).GET());
    }

    /**
     * Posts a form to a wiki page with the {@code get} action and the plain output syntax.
     *
     * @param pagePath the path of the page under {@code /bin/get/} (e.g. {@code License/Code/LicenseGenerator})
     * @param parameters the form fields
     * @return the response
     */
    Response postPage(String pagePath, Map<String, String> parameters) throws Exception
    {
        return send(request(this.binURL + "get/" + pagePath + "?outputSyntax=plain")
            .header(CONTENT_TYPE, "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(encode(parameters))));
    }

    /**
     * Decodes a license through the {@code License.Code.DecodeLicense} test page (see {@code DecodeLicense.wiki}).
     *
     * @param key the license, Base64 encoded
     * @return the decoded license, as JSON
     */
    JsonNode decode(String key) throws Exception
    {
        Response response = postPage("License/Code/DecodeLicense", Map.of("license", key));
        if (response.getStatus() != 200) {
            throw new IllegalStateException("Failed to decode the license: " + response);
        }
        return response.getJson();
    }

    private HttpRequest.Builder request(String url)
    {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url));
        if (this.authorization != null) {
            builder.header(AUTHORIZATION, this.authorization);
        }
        return builder;
    }

    private Response send(HttpRequest.Builder builder) throws Exception
    {
        return new Response(this.httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString()));
    }

    private static String encode(Map<String, String> parameters)
    {
        return parameters.entrySet().stream()
            .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + '='
                + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    }
}
