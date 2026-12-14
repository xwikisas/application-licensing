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
package com.xwiki.licensing.test.po;

import java.util.Arrays;

import org.openqa.selenium.By;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.ui.po.ViewPage;

/**
 * The admin report of the License Issuing API usage per account ({@code License.API.Report}), for the current month.
 *
 * @version $Id$
 * @since 1.34
 */
public class LicenseUsageReportPage extends ViewPage
{
    private static final LocalDocumentReference REFERENCE =
        new LocalDocumentReference(Arrays.asList("License", "API"), "Report");

    /**
     * Opens the report of the current month.
     *
     * @return the page
     */
    public static LicenseUsageReportPage gotoPage()
    {
        getUtil().gotoPage(REFERENCE);
        return new LicenseUsageReportPage();
    }

    /**
     * @param account the account (e.g. {@code XWiki.partner})
     * @return the number of licenses the account issued in the period
     */
    public int getIssuedLicenseCount(String account)
    {
        return Integer.parseInt(getDriver().findElement(By.xpath(String.format(
            "//table[contains(@class, 'licensing-report-summary')]//tr[contains(th, '(%s)')]/td[last()]", account)))
            .getText().trim());
    }

    /**
     * @param instanceId an instance of an account listed in the report
     * @return where the instance comes from ("API" or "Import")
     */
    public String getOrigin(String instanceId)
    {
        return getDriver().findElement(By.xpath(String.format(
            "//table[contains(@class, 'licensing-report-instances')]//tr[td/code = '%s']/td[5]", instanceId)))
            .getText();
    }

    /**
     * @return the error the page shows instead of its content, for instance to a user who may not use it
     */
    public String getErrorMessage()
    {
        return getDriver().findElement(By.cssSelector("#xwikicontent .box.errormessage")).getText();
    }
}
