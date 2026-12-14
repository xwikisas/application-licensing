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

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.xwiki.livedata.test.po.TableLayoutElement;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.rest.model.jaxb.Object;
import org.xwiki.rest.model.jaxb.Objects;
import org.xwiki.rest.model.jaxb.Page;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.integration.junit.LogCaptureConfiguration;
import org.xwiki.test.ui.TestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xwiki.licensing.test.po.InstanceImportPage;
import com.xwiki.licensing.test.po.LicenseIssuingInstancesPage;
import com.xwiki.licensing.test.po.LicenseIssuingPage;
import com.xwiki.licensing.test.po.LicenseUsageReportPage;
import com.xwiki.licensing.test.po.LicensesAdminPage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Functional tests for the License Issuing API of the store: the REST API, the licenses it issues compared to the ones
 * Sales generates, the import of an instance licensed before the API, the store pages of the account owner and of
 * Sales, and who may use the administration pages. The licensor of the test instance checks that the issued licenses
 * are accepted.
 *
 * @version $Id$
 */
@UITest
class LicenseIssuingIT
{
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String FEATURE = "com.xwiki.licensing:application-licensing-test-example";

    private static final String PRODUCT = "itProduct";

    private static final String PARTNER = "partner";

    private static final String PARTNER_PASSWORD = "partnerPassword";

    private static final String ACCOUNT = "XWiki." + PARTNER;

    private static final String POLICY_CLASS = "License.Code.API.PolicyClass";

    private static final List<String> POLICIES_SPACE = Arrays.asList("License", "Code", "API", "Policies");

    private static final String PROD = "prod";

    private static final String TEST = "test";

    private static final String LICENSES = "/licenses";

    private static final String INSTANCES = "instances";

    private static final String INSTANCE_ID = "instanceId";

    private static final String LICENSES_FIELD = "licenses";

    private static final String EXPIRATION_DATE = "expirationDate";

    private static final String KEY = "key";

    private static final String USAGE = "usage";

    private static final String TOTAL_USERS = "totalUsers";

    private static final String ISSUANCES = "issuancesLast24Hours";

    private static final String MAX_ISSUANCES_PER_DAY = "maxIssuancesPerDay";

    private static final String MAY_CHOOSE_INSTANCE_ID = "mayChooseInstanceId";

    private static final String MAY_PROMOTE_TEST_INSTANCES = "mayPromoteTestInstances";

    private static final String LICENSE_ADDED = "License successfully added!";

    private static final String USER_PASSWORD = "pass";

    private static final WikiReference MAIN_WIKI = new WikiReference("xwiki");

    private static final SpaceReference LICENSE_SPACE = new SpaceReference("License", MAIN_WIKI);

    private static final SpaceReference CODE_API_SPACE =
        new SpaceReference("API", new SpaceReference("Code", LICENSE_SPACE));

    private static final String REPORT_PAGE = "License/API/Report";

    private static final String CSV_HEADER = "account,policyEnabled,instanceId";

    /**
     * The test instance issued through the REST API by the first test.
     */
    private static String testInstanceId;

    /**
     * The instance id of the test XWiki instance, licensed by hand like Sales does before it's imported.
     */
    private static String thisInstanceId;

    /**
     * Builds the fixture of all the tests: the signing keys, a product and an account with its policy. The tests run
     * nested in {@link AllIT}, where a static {@code @BeforeAll} isn't supported.
     */
    private static void setUpAccount(TestUtils setup) throws Exception
    {
        setup.loginAsSuperAdmin();
        LicensingFixture.useTestCertificates(setup);
        LicensingFixture.createPageFromResource(LicensingFixture.codePage("DecodeLicense"), setup);

        // The product licenses the example extension. Its version is a snapshot, so it's given: the latest stable
        // version would be used otherwise.
        saveObject(setup, new LocalDocumentReference(Arrays.asList("License", "Code", "API", "Products"), PRODUCT),
            "License.Code.API.ProductClass", Map.of(
                "featureIds", FEATURE,
                "extensionVersions", FEATURE + '=' + System.getProperty("licensing.version"),
                "renewedFeatureIds", FEATURE));

        // The account that uses the API, and its policy.
        setup.createUser(PARTNER, PARTNER_PASSWORD, null, "first_name", "Pat", "last_name", "Partner");
        saveObject(setup, new LocalDocumentReference(POLICIES_SPACE, PARTNER), POLICY_CLASS, Map.ofEntries(
            Map.entry("account", ACCOUNT),
            Map.entry("enabled", "1"),
            Map.entry("products", PRODUCT),
            Map.entry("allowedEnvironments", "prod|test"),
            Map.entry("prodDurations", "1y"),
            Map.entry("testDurations", "1m"),
            Map.entry("maxUserCount", "100"),
            Map.entry("defaultUserCount", "20"),
            Map.entry("maxBatchSize", "2"),
            Map.entry("licenseeModes", "partner"),
            Map.entry("defaultLicenseeMode", "partner"),
            Map.entry("licenseeFirstName", "Pat"),
            Map.entry("licenseeLastName", "Partner"),
            Map.entry("licenseeEmail", "pat@partner.example"),
            Map.entry("supportLevels", "silver"),
            Map.entry("defaultSupport", "silver")));
    }

    @Test
    @Order(1)
    void issueThroughRest(TestUtils setup, LogCaptureConfiguration logCaptureConfiguration) throws Exception
    {
        setUpAccount(setup);

        // A guest is not authenticated.
        LicensingApiClient.Response response = new LicensingApiClient(setup, null, null).get("/policy");
        assertEquals(401, response.getStatus(), response.toString());
        assertEquals("unauthenticated", response.getErrorCode());

        LicensingApiClient partner = new LicensingApiClient(setup, PARTNER, PARTNER_PASSWORD);
        response = partner.get("/policy");
        assertEquals(200, response.getStatus(), response.toString());
        JsonNode policy = response.getJson();
        assertEquals(PRODUCT, policy.path("products").path(0).asText());
        assertEquals(0, policy.path(USAGE).path(ISSUANCES).asInt());

        // A new test instance.
        response = partner.issue("{\"product\": \"itProduct\", \"environment\": \"test\", \"duration\": \"1m\","
            + " \"maxUserCount\": 10, \"domain\": \"staging.partner.example\"}");
        assertEquals(201, response.getStatus(), response.toString());
        JsonNode instance = response.getJson().path(INSTANCES).path(0);
        testInstanceId = instance.path(INSTANCE_ID).asText();
        assertEquals(TEST, instance.path("environment").asText());
        assertEquals(1, instance.path(LICENSES_FIELD).size());
        JsonNode license = instance.path(LICENSES_FIELD).path(0);
        assertEquals(FEATURE, license.path("featureId").asText());
        assertEquals("TRIAL", license.path("type").asText());
        assertEquals(license.path(KEY).asText(), instance.path("keys").asText());

        // The key is a trial license, signed by the trial issuer, for the new instance.
        JsonNode decoded = superAdmin(setup).decode(license.path(KEY).asText());
        assertTrue(decoded.path("signed").asBoolean());
        assertEquals("TRIAL", decoded.path("type").asText());
        assertEquals(List.of(testInstanceId), toList(decoded.path("instanceIds")));
        assertTrue(toList(decoded.path("featureIds")).contains(FEATURE));
        assertEquals(10, decoded.path("maxUserCount").asLong());
        assertEquals("pat@partner.example", decoded.path("licensee").path("email").asText());
        assertEquals("silver", decoded.path("licensee").path("support").asText());
        assertTrue(toList(decoded.path("certificates")).stream().anyMatch(subject -> subject.startsWith(
            "CN=Trial License Issuer " + Calendar.getInstance().get(Calendar.YEAR))));
        long expirationDate = toMillis(license.path(EXPIRATION_DATE));
        assertEquals(expirationDate, decoded.path(EXPIRATION_DATE).asLong());
        Instant expiration = Instant.ofEpochMilli(expirationDate);
        assertTrue(expiration.isAfter(Instant.now().plus(27, ChronoUnit.DAYS)), expiration.toString());
        assertTrue(expiration.isBefore(Instant.now().plus(32, ChronoUnit.DAYS)), expiration.toString());

        // The account finds the license again, by instance and by id.
        response = partner.get(LICENSES + "?instanceId=" + testInstanceId);
        assertEquals(200, response.getStatus(), response.toString());
        assertEquals(license.path(KEY).asText(), response.getJson().path(INSTANCES).path(0).path("keys").asText());
        String licenseId = license.path("licenseId").asText();
        response = partner.get(LICENSES + '/' + licenseId);
        assertEquals(200, response.getStatus(), response.toString());
        assertEquals(license.path(KEY).asText(), response.getJson().path(KEY).asText());
        assertEquals(404, partner.get(LICENSES + '/' + UUID.randomUUID()).getStatus());

        // The list comes in pages.
        response = partner.get(LICENSES + "?number=1");
        assertEquals(200, response.getStatus(), response.toString());
        assertEquals(1, response.getJson().path(INSTANCES).size());
        assertEquals(1, response.getJson().path("total").asInt());
        assertEquals(1, response.getJson().path("number").asInt());
        assertEquals(0, partner.get(LICENSES + "?start=1").getJson().path(INSTANCES).size());
        response = partner.get(LICENSES + "?number=all");
        assertEquals(400, response.getStatus(), response.toString());
        assertEquals("invalidRequest", response.getErrorCode());

        // The usage counts the new instance. The total users count only the production instances.
        JsonNode usage = partner.get("/policy").getJson().path(USAGE);
        assertEquals(1, usage.path(ISSUANCES).asInt());
        assertEquals(1, usage.path("activeTestInstances").asInt());
        assertEquals(0, usage.path(TOTAL_USERS).asLong());

        // A renewal extends the current license.
        String renewal = String.format(
            "{\"product\": \"itProduct\", \"environment\": \"test\", \"instanceId\": \"%s\", \"duration\": \"1m\"}",
            testInstanceId);
        response = partner.issue(renewal);
        assertEquals(201, response.getStatus(), response.toString());
        JsonNode renewed = response.getJson().path(INSTANCES).path(0).path(LICENSES_FIELD).path(0);
        assertNotEquals(licenseId, renewed.path("licenseId").asText());
        assertTrue(toMillis(renewed.path(EXPIRATION_DATE)) > expirationDate);

        // The same request sent again (a retry after a timeout) gets the same license, and nothing is issued.
        response = partner.issue(renewal);
        assertEquals(201, response.getStatus(), response.toString());
        assertTrue(response.getJson().path("replayed").asBoolean(), response.toString());
        assertEquals(renewed.path("licenseId").asText(),
            response.getJson().path(INSTANCES).path(0).path(LICENSES_FIELD).path(0).path("licenseId").asText());
        assertEquals(2, partner.get("/policy").getJson().path(USAGE).path(ISSUANCES).asInt());

        // A test instance can't become a production one, unless the policy allows promotions.
        String promotion = String.format(
            "{\"product\": \"itProduct\", \"environment\": \"prod\", \"instanceId\": \"%s\", \"duration\": \"1y\"}",
            testInstanceId);
        response = partner.issue(promotion);
        assertEquals(409, response.getStatus(), response.toString());
        assertEquals("environmentConflict", response.getErrorCode());
        setPolicyValue(setup, MAY_PROMOTE_TEST_INSTANCES, "1");
        try {
            response = partner.issue(promotion);
            assertEquals(201, response.getStatus(), response.toString());
            JsonNode promoted = response.getJson().path(INSTANCES).path(0);
            assertEquals("prod", promoted.path("environment").asText());
            assertEquals(List.of(PRODUCT), toList(promoted.path("products")));
            JsonNode paid = promoted.path(LICENSES_FIELD).path(0);
            assertEquals("PAID", paid.path("type").asText());
            // Counted from today, not from the end of the trial.
            Instant paidExpiration = Instant.parse(paid.path(EXPIRATION_DATE).asText());
            assertTrue(paidExpiration.isBefore(Instant.now().plus(367, ChronoUnit.DAYS)), paidExpiration.toString());
            assertEquals(paid.path(KEY).asText(), promoted.path("keys").asText());

            // A production instance never goes back to test.
            response = partner.issue(String.format(
                "{\"product\": \"itProduct\", \"environment\": \"test\", \"instanceId\": \"%s\", \"duration\": \"1m\"}",
                testInstanceId));
            assertEquals(409, response.getStatus(), response.toString());
            assertEquals("environmentConflict", response.getErrorCode());
        } finally {
            setPolicyValue(setup, MAY_PROMOTE_TEST_INSTANCES, "0");
        }

        // The account can't choose new instance ids.
        response = partner.issue(String.format(
            "{\"product\": \"itProduct\", \"environment\": \"test\", \"instanceId\": \"%s\", \"duration\": \"1m\"}",
            UUID.randomUUID()));
        assertEquals(403, response.getStatus(), response.toString());
        assertEquals("instanceIdNotAllowed", response.getErrorCode());

        // The daily limit, reached: the account is told when to retry, and an alert is sent (nobody gets it here).
        logCaptureConfiguration.registerExpected("No recipient with an email for the alert");
        setPolicyValue(setup, MAX_ISSUANCES_PER_DAY, "2");
        try {
            response = partner.issue("{\"product\": \"itProduct\", \"environment\": \"test\", \"duration\": \"1m\"}");
            assertEquals(429, response.getStatus(), response.toString());
            assertEquals("rateLimited", response.getErrorCode());
            // Retry-After is an HTTP date. The window is 24 hours.
            Instant retryAfter = ZonedDateTime.parse(response.getHeader("Retry-After").orElseThrow(),
                DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            assertTrue(retryAfter.isAfter(Instant.now().minus(1, ChronoUnit.MINUTES)), retryAfter.toString());
            assertTrue(retryAfter.isBefore(Instant.now().plus(25, ChronoUnit.HOURS)), retryAfter.toString());
            // The body gives the same delay in seconds.
            long seconds = response.getJson().path("retryAfter").asLong();
            assertTrue(Math.abs(Instant.now().plusSeconds(seconds).getEpochSecond() - retryAfter.getEpochSecond()) < 60,
                response.toString());
        } finally {
            setPolicyValue(setup, MAX_ISSUANCES_PER_DAY, "");
        }
    }

    @Test
    @Order(2)
    void issueLikeSales(TestUtils setup) throws Exception
    {
        // A production instance through the API.
        LicensingApiClient partner = new LicensingApiClient(setup, PARTNER, PARTNER_PASSWORD);
        LicensingApiClient.Response response = partner.issue(
            "{\"product\": \"itProduct\", \"environment\": \"prod\", \"duration\": \"1y\", \"maxUserCount\": 20}");
        assertEquals(201, response.getStatus(), response.toString());
        JsonNode apiLicense = response.getJson().path(INSTANCES).path(0).path(LICENSES_FIELD).path(0);
        assertEquals("PAID", apiLicense.path("type").asText());
        // With the instance promoted by the previous test, which got the default user count.
        JsonNode usage = partner.get("/policy").getJson().path(USAGE);
        assertEquals(2, usage.path("activeProdInstances").asInt());
        assertEquals(40, usage.path(TOTAL_USERS).asLong());

        // The same license, generated by Sales for this XWiki instance (the way XWiki Network generates the licenses
        // of the orders), with the expiration date of the API license.
        setup.loginAsSuperAdmin();
        thisInstanceId = LicensesAdminPage.gotoPage().getInstanceId();
        LicensingApiClient superAdmin = superAdmin(setup);
        response = superAdmin.postPage("License/Code/LicenseGenerator", Map.of(
            "firstName", "Pat",
            "lastName", "Partner",
            "email", "pat@partner.example",
            INSTANCE_ID, thisInstanceId,
            "featureId", FEATURE,
            "extensionVersion", System.getProperty("licensing.version"),
            "licenseType", "paid",
            "support", "silver",
            "maxUserCount", "20",
            EXPIRATION_DATE, String.valueOf(toMillis(apiLicense.path(EXPIRATION_DATE)))));
        assertEquals(200, response.getStatus(), response.toString());
        String salesKey = response.getBody().trim();

        // Both licenses are the same, except for their id and their instance.
        ObjectNode fromApi = (ObjectNode) superAdmin.decode(apiLicense.path(KEY).asText());
        ObjectNode fromSales = (ObjectNode) superAdmin.decode(salesKey);
        assertEquals(List.of(thisInstanceId), toList(fromSales.path("instanceIds")));
        assertTrue(fromApi.path("signed").asBoolean());
        for (ObjectNode license : List.of(fromApi, fromSales)) {
            license.remove(List.of("id", "instanceIds"));
        }
        assertEquals(fromSales, fromApi);
    }

    @Test
    @Order(3)
    void importAndRenewThisInstance(TestUtils setup) throws Exception
    {
        // This instance has licenses generated by hand (see the previous test), so even an account that may choose
        // instance ids can't take it: it has to be imported first.
        LicensingApiClient partner = new LicensingApiClient(setup, PARTNER, PARTNER_PASSWORD);
        String renewal = String.format(
            "{\"product\": \"itProduct\", \"environment\": \"prod\", \"instanceId\": \"%s\", \"duration\": \"1y\"}",
            thisInstanceId);
        setup.loginAsSuperAdmin();
        setPolicyValue(setup, MAY_CHOOSE_INSTANCE_ID, "1");
        try {
            LicensingApiClient.Response response = partner.issue(renewal);
            assertEquals(409, response.getStatus(), response.toString());
            assertEquals("instanceNotImported", response.getErrorCode());
        } finally {
            setPolicyValue(setup, MAY_CHOOSE_INSTANCE_ID, "0");
        }

        String csv = thisInstanceId + ",prod,localhost";
        InstanceImportPage importPage = InstanceImportPage.gotoPage().dryRun(ACCOUNT, PRODUCT, csv);
        assertEquals("Dry run: nothing was written", importPage.getResultTitle());
        assertEquals("To import", importPage.getStatus(thisInstanceId));
        assertEquals(PRODUCT, importPage.getProducts(thisInstanceId));
        // Without a product, the instance gets the products of the policy that its licenses cover.
        importPage = importPage.importInstances(ACCOUNT, null, csv);
        assertEquals("Import done", importPage.getResultTitle());
        assertEquals("Imported", importPage.getStatus(thisInstanceId));
        assertEquals(PRODUCT, importPage.getProducts(thisInstanceId));

        // The renewal counts from the end of the current license.
        LicensingApiClient.Response response = partner.issue(renewal);
        assertEquals(201, response.getStatus(), response.toString());
        JsonNode license = response.getJson().path(INSTANCES).path(0).path(LICENSES_FIELD).path(0);
        Instant expiration = Instant.ofEpochMilli(toMillis(license.path(EXPIRATION_DATE)));
        assertTrue(expiration.isAfter(Instant.now().plus(700, ChronoUnit.DAYS)), expiration.toString());

        // The licensor of this instance accepts the license.
        LicensesAdminPage licensesAdminPage = LicensesAdminPage.gotoPage();
        assertEquals(LICENSE_ADDED, licensesAdminPage.addLicense(license.path(KEY).asText()));
        assertEquals(DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneOffset.UTC).format(expiration),
            licensesAdminPage.getLiveTable().getCell(licensesAdminPage.getLiveTable().getRow(1), 3).getText());
        assertEquals("Hello", setup.gotoPage("Example", "WebHome").getContent());
    }

    @Test
    @Order(4)
    void manageLicensesFromTheStore(TestUtils setup) throws Exception
    {
        LicensingApiClient partner = new LicensingApiClient(setup, PARTNER, PARTNER_PASSWORD);
        JsonNode usage = partner.get("/policy").getJson().path(USAGE);

        // The account owner sees the policy and the usage of the account.
        setup.login(PARTNER, PARTNER_PASSWORD);
        LicenseIssuingPage page = LicenseIssuingPage.gotoPage();
        assertEquals(PRODUCT, page.getPolicyValue("Products"));
        assertEquals(usage.path(ISSUANCES).asText(), page.getUsage("Licenses issued in the last 24 hours"));

        // ...and issues a license from the store.
        page = page.issue(TEST, "5", "1m");
        assertEquals("Licenses issued for 1 instance(s).", page.getSuccessMessage());
        List<String> issued = page.getIssuedInstanceIds();
        assertEquals(1, issued.size());
        String instanceId = issued.get(0);
        TableLayoutElement licenses = page.getLicenses();
        licenses.filterColumn("Instance Id", instanceId);
        licenses.waitUntilRowCountEqualsTo(1);
        licenses.assertRow("Instance Id", instanceId);

        // The keys of the instance, as the page gives them, are the ones of the REST API.
        LicensingApiClient.Response keys =
            partner.getPage("License/API/WebHome", Map.of("action", "keys", INSTANCE_ID, instanceId));
        assertEquals(200, keys.getStatus(), keys.toString());
        assertEquals(partner.get(LICENSES + "?instanceId=" + instanceId).getJson().path(INSTANCES).path(0)
            .path("keys").asText(), keys.getBody());
        assertFalse(keys.getBody().isEmpty());

        // Sales sees the instances of the API and the usage report.
        setup.loginAsSuperAdmin();
        TableLayoutElement instances = LicenseIssuingInstancesPage.gotoPage().getInstances();
        instances.filterColumn("Instance Id", instanceId);
        instances.waitUntilRowCountEqualsTo(1);
        instances.assertRow("Instance Id", instanceId);

        LicenseUsageReportPage report = LicenseUsageReportPage.gotoPage();
        assertEquals(partner.get("/policy").getJson().path(USAGE).path(ISSUANCES).asInt(),
            report.getIssuedLicenseCount(ACCOUNT));
        assertEquals("API", report.getOrigin(testInstanceId));
        assertEquals("Import", report.getOrigin(thisInstanceId));
    }

    @Test
    @Order(5)
    void useTheAdministrationPagesWithoutBeingAdmin(TestUtils setup) throws Exception
    {
        // The people who onboard partners get their rights through a group: edit on License.API, where the report, the
        // import and the instance records are, and view on the policies and the products, listed by the import. None
        // of them is an admin. Another user may only view License.API.
        setup.loginAsSuperAdmin();
        String manager = "licenseManager";
        String viewer = "licenseViewer";
        setup.createUser(manager, USER_PASSWORD, null);
        setup.createUser(viewer, USER_PASSWORD, null);
        String group = "XWiki.LicenseApiGroup";
        setup.addObject("XWiki", "LicenseApiGroup", "XWiki.XWikiGroups", "member", "XWiki." + manager);
        SpaceReference apiSpace = new SpaceReference("API", LICENSE_SPACE);
        setup.setRightsOnSpace(apiSpace, group, null, "view,edit", true);
        setup.setRightsOnSpace(apiSpace, null, "XWiki." + viewer, "view", true);
        setup.setRightsOnSpace(new SpaceReference("Policies", CODE_API_SPACE), group, null, "view", true);
        setup.setRightsOnSpace(new SpaceReference("Products", CODE_API_SPACE), group, null, "view", true);
        int issued = new LicensingApiClient(setup, PARTNER, PARTNER_PASSWORD).get("/policy").getJson().path(USAGE)
            .path(ISSUANCES).asInt();

        // A member of the group uses the usage report, its CSV export and the import, which the owner page links to.
        setup.login(manager, USER_PASSWORD);
        assertEquals(List.of("Import Instances", "License Usage Report", "License Issuing API Instances"),
            LicenseIssuingPage.gotoPage().getAdministrationLinks());
        assertEquals(issued, LicenseUsageReportPage.gotoPage().getIssuedLicenseCount(ACCOUNT));
        LicensingApiClient.Response csv =
            new LicensingApiClient(setup, manager, USER_PASSWORD).getPage(REPORT_PAGE, Map.of("format", "csv"));
        assertEquals(200, csv.getStatus(), csv.toString());
        assertTrue(csv.getBody().startsWith(CSV_HEADER), csv.toString());
        String unknownInstanceId = UUID.randomUUID().toString();
        InstanceImportPage importPage =
            InstanceImportPage.gotoPage().dryRun(ACCOUNT, PRODUCT, unknownInstanceId + ",test,");
        assertEquals("Dry run: nothing was written", importPage.getResultTitle());
        assertEquals("Mismatch", importPage.getStatus(unknownInstanceId));

        // Viewing License.API isn't enough.
        setup.login(viewer, USER_PASSWORD);
        String refused = "Only the users who can edit the License.API space of the main wiki can use this page.";
        assertEquals(List.of(), LicenseIssuingPage.gotoPage().getAdministrationLinks());
        assertEquals(refused, LicenseUsageReportPage.gotoPage().getErrorMessage());
        assertEquals(refused, InstanceImportPage.gotoPage().getErrorMessage());
        csv = new LicensingApiClient(setup, viewer, USER_PASSWORD).getPage(REPORT_PAGE, Map.of("format", "csv"));
        assertFalse(csv.getBody().startsWith(CSV_HEADER), csv.toString());
    }

    private static void saveObject(TestUtils setup, LocalDocumentReference reference, String className,
        Map<String, String> properties) throws Exception
    {
        Page page = setup.rest().page(reference);
        Object object = setup.rest().object(reference, className);
        properties.forEach((name, value) -> object.withProperties(TestUtils.RestTestUtils.property(name, value)));
        page.setObjects(new Objects().withObjectSummaries(object));
        setup.rest().save(page);
    }

    /**
     * @return a client that calls as superadmin, e.g. to decode licenses (the helper page is in the admin-only space)
     */
    private static LicensingApiClient superAdmin(TestUtils setup)
    {
        return new LicensingApiClient(setup, TestUtils.SUPER_ADMIN_CREDENTIALS.getUserName(),
            TestUtils.SUPER_ADMIN_CREDENTIALS.getPassword());
    }

    private static void setPolicyValue(TestUtils setup, String property, String value)
    {
        setup.updateObject(POLICIES_SPACE, PARTNER, POLICY_CLASS, 0, property, value);
    }

    private static long toMillis(JsonNode isoDate)
    {
        return Instant.parse(isoDate.asText()).toEpochMilli();
    }

    private static List<String> toList(JsonNode array)
    {
        return Arrays.asList(JSON.convertValue(array, String[].class));
    }
}
