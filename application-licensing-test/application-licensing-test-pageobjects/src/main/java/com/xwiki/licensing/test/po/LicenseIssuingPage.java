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
import java.util.List;
import java.util.stream.Collectors;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;
import org.openqa.selenium.support.ui.Select;
import org.xwiki.livedata.test.po.LiveDataElement;
import org.xwiki.livedata.test.po.TableLayoutElement;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.ui.po.ViewPage;

/**
 * The License Issuing API page of an account owner on the store ({@code License.API.WebHome}): the policy of the
 * account and its usage, the licenses of the account, and the form that issues or renews licenses.
 *
 * @version $Id$
 * @since 1.34
 */
public class LicenseIssuingPage extends ViewPage
{
    private static final LocalDocumentReference REFERENCE =
        new LocalDocumentReference(Arrays.asList("License", "API"), "WebHome");

    private static final By CELL = By.tagName("td");

    @FindBy(css = "form.licensing-issue")
    private WebElement issueForm;

    /**
     * Opens the page as the current user.
     *
     * @return the page
     */
    public static LicenseIssuingPage gotoPage()
    {
        getUtil().gotoPage(REFERENCE);
        return new LicenseIssuingPage();
    }

    /**
     * @param label the label of a policy setting, as displayed (e.g. "Products")
     * @return the value of the setting
     */
    public String getPolicyValue(String label)
    {
        return getRow("licensing-policy", label).findElement(CELL).getText();
    }

    /**
     * @param label the label of a usage counter, as displayed (e.g. "Licenses issued in the last 24 hours")
     * @return the current value of the counter
     */
    public String getUsage(String label)
    {
        return getRow("licensing-usage", label).findElement(CELL).getText();
    }

    /**
     * Fills the issue form and submits it. The other fields keep their default values.
     *
     * @param environment the environment ({@code prod} or {@code test})
     * @param maxUserCount the number of users
     * @param duration the duration of the licenses, as the API takes it (e.g. {@code 1m})
     * @return the page displayed after the licenses are issued, or the form with the error
     */
    public LicenseIssuingPage issue(String environment, String maxUserCount, String duration)
    {
        new Select(this.issueForm.findElement(By.id("licensingIssueEnvironment"))).selectByValue(environment);
        // The page then offers only the durations of the chosen environment.
        By durationOption = By.cssSelector(String.format("#licensingIssueDuration option[value='%s']", duration));
        getDriver().waitUntilCondition(driver -> driver.findElement(durationOption).isEnabled());
        new Select(this.issueForm.findElement(By.id("licensingIssueDuration"))).selectByValue(duration);
        WebElement users = this.issueForm.findElement(By.id("licensingIssueUsers"));
        users.clear();
        users.sendKeys(maxUserCount);

        getDriver().addPageNotYetReloadedMarker();
        this.issueForm.findElement(By.cssSelector("button[type='submit']")).click();
        getDriver().waitUntilPageIsReloaded();
        return new LicenseIssuingPage();
    }

    /**
     * @return the title of the message displayed after licenses are issued
     */
    public String getSuccessMessage()
    {
        return getDriver().findElement(By.cssSelector(".licensing-issued strong")).getText();
    }

    /**
     * @return the instance ids listed in the message displayed after licenses are issued
     */
    public List<String> getIssuedInstanceIds()
    {
        return getDriver().findElements(By.cssSelector(".licensing-issued-instances li code")).stream()
            .map(WebElement::getText).collect(Collectors.toList());
    }

    /**
     * @return the licenses of the account
     */
    public TableLayoutElement getLicenses()
    {
        return new LiveDataElement("licensing-owner-licenses").getTableLayout();
    }

    /**
     * @return the titles of the administration pages the page links to (the import, the usage report and the instance
     *     list), shown only to the users who may use them; empty when there are none
     */
    public List<String> getAdministrationLinks()
    {
        return getDriver().findElementsWithoutWaiting(By.xpath("//div[@id = 'xwikicontent']//a[contains(@href, "
            + "'/License/API/Import') or contains(@href, '/License/API/Report') or contains(@href, "
            + "'/License/API/Instances')]")).stream().map(WebElement::getText).collect(Collectors.toList());
    }

    private WebElement getRow(String tableClass, String label)
    {
        return getDriver().findElement(By.xpath(String.format(
            "//table[contains(@class, '%s')]//tr[normalize-space(th) = '%s']", tableClass, label)));
    }
}
