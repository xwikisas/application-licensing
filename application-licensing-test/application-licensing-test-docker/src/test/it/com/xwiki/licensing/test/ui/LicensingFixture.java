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

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.apache.commons.io.IOUtils;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.ui.TestUtils;
import org.xwiki.test.ui.po.ViewPage;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Fixtures shared by the functional tests of the Licensing application.
 *
 * @version $Id$
 */
final class LicensingFixture
{
    private static final String CODE = "Code";

    private static final String LICENSE = "License";

    private LicensingFixture()
    {
    }

    /**
     * Generates the test signing keys and certificates (once per instance) and makes the licensor trust them. The
     * licensor trusts only hardcoded certificates, so the second part is needed after each restart. Requires a user
     * with programming rights to be logged in.
     *
     * @param setup the test utilities
     */
    static void useTestCertificates(TestUtils setup) throws Exception
    {
        LocalDocumentReference generateCertificatesAndKeys = codePage("GenerateCertificatesAndKeys");
        if (createPageFromResource(generateCertificatesAndKeys, setup)) {
            setup.gotoPage(generateCertificatesAndKeys, "view", "proceed=1");
        }

        LocalDocumentReference useCertificates = codePage("UseCertificates");
        createPageFromResource(useCertificates, setup);
        setup.gotoPage(useCertificates, "view", "proceed=1");
        assertEquals("OK", new ViewPage().getContent());
    }

    /**
     * @param name the name of a page in the {@code License.Code} space
     * @return the reference of that page
     */
    static LocalDocumentReference codePage(String name)
    {
        return new LocalDocumentReference(Arrays.asList(LICENSE, CODE), name);
    }

    /**
     * Creates the specified page with the content of the test resource having the same name, if it doesn't exist.
     *
     * @param reference the page to create
     * @param setup the test utilities
     * @return {@code true} if the page was created, {@code false} if it already existed
     */
    static boolean createPageFromResource(LocalDocumentReference reference, TestUtils setup) throws Exception
    {
        if (setup.rest().exists(reference)) {
            return false;
        }

        try (InputStream content = LicensingFixture.class.getResourceAsStream("/" + reference.getName() + ".wiki")) {
            setup.rest().savePage(reference, IOUtils.toString(content, StandardCharsets.UTF_8), "");
        }
        return true;
    }
}
