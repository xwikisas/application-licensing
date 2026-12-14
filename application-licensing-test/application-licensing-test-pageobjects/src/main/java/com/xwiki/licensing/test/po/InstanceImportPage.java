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
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.openqa.selenium.support.ui.Select;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.ui.po.ViewPage;

/**
 * The admin page that imports the instances licensed before the License Issuing API ({@code License.API.Import}).
 *
 * @version $Id$
 * @since 1.34
 */
public class InstanceImportPage extends ViewPage
{
    private static final LocalDocumentReference REFERENCE =
        new LocalDocumentReference(Arrays.asList("License", "API"), "Import");

    @FindBy(css = "form.licensing-import")
    private WebElement form;

    /**
     * Opens the page as the current user.
     *
     * @return the page
     */
    public static InstanceImportPage gotoPage()
    {
        getUtil().gotoPage(REFERENCE);
        return new InstanceImportPage();
    }

    /**
     * Checks the instances without importing them.
     *
     * @param account the account that will own the instances (e.g. {@code XWiki.partner})
     * @param product the product of the instances, or {@code null} to take, for each instance, the products of the
     *     account's policy that its licenses cover
     * @param csv the instances, one {@code instanceId,environment,domain} line each
     * @return the page that lists the result
     */
    public InstanceImportPage dryRun(String account, String product, String csv)
    {
        return submit(account, product, csv, "check");
    }

    /**
     * Imports the instances.
     *
     * @param account the account that will own the instances (e.g. {@code XWiki.partner})
     * @param product the product of the instances, or {@code null} to take, for each instance, the products of the
     *     account's policy that its licenses cover
     * @param csv the instances, one {@code instanceId,environment,domain} line each
     * @return the page that lists the result
     */
    public InstanceImportPage importInstances(String account, String product, String csv)
    {
        return submit(account, product, csv, "import");
    }

    /**
     * @return the title of the result (it says whether it was a dry run)
     */
    public String getResultTitle()
    {
        return getDriver().findElement(By.cssSelector("#xwikicontent div.h2[role='heading']")).getText();
    }

    /**
     * @param instanceId an instance id listed in the result
     * @return the status of that instance (e.g. "To import" or "Imported")
     */
    public String getStatus(String instanceId)
    {
        return getResultCell(instanceId, 6);
    }

    /**
     * @param instanceId an instance id listed in the result
     * @return the details given for that instance, empty when there are none
     */
    public String getDetails(String instanceId)
    {
        return getResultCell(instanceId, 7);
    }

    /**
     * @param instanceId an instance id listed in the result
     * @return the products recorded for that instance, comma separated, empty when the line isn't imported
     */
    public String getProducts(String instanceId)
    {
        return getResultCell(instanceId, 5);
    }

    private String getResultCell(String instanceId, int column)
    {
        return getDriver().findElement(By.xpath(String.format(
            "//table[contains(@class, 'licensing-import-result')]//tr[td/code = '%s']/td[%d]", instanceId, column)))
            .getText();
    }

    private InstanceImportPage submit(String account, String product, String csv, String action)
    {
        new Select(this.form.findElement(By.id("licensingImportAccount"))).selectByValue(account);
        new Select(this.form.findElement(By.id("licensingImportProduct"))).selectByValue(product != null ? product : "");
        WebElement csvField = this.form.findElement(By.id("licensingImportCsv"));
        csvField.clear();
        csvField.sendKeys(csv);

        getDriver().addPageNotYetReloadedMarker();
        this.form.findElement(By.cssSelector(String.format("button[name='action'][value='%s']", action))).click();
        getDriver().waitUntilPageIsReloaded();
        return new InstanceImportPage();
    }

    /**
     * @return the error the page shows instead of its content, for instance to a user who may not use it
     */
    public String getErrorMessage()
    {
        return getDriver().findElement(By.cssSelector("#xwikicontent .box.errormessage")).getText();
    }
}
