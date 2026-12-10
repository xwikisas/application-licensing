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

import org.xwiki.livedata.test.po.LiveDataElement;
import org.xwiki.livedata.test.po.TableLayoutElement;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.test.ui.po.ViewPage;

/**
 * The list of the instances used through the License Issuing API, for Sales ({@code License.API.Instances.WebHome}).
 *
 * @version $Id$
 * @since 1.34
 */
public class LicenseIssuingInstancesPage extends ViewPage
{
    private static final LocalDocumentReference REFERENCE =
        new LocalDocumentReference(Arrays.asList("License", "API", "Instances"), "WebHome");

    /**
     * Opens the page as the current user.
     *
     * @return the page
     */
    public static LicenseIssuingInstancesPage gotoPage()
    {
        getUtil().gotoPage(REFERENCE);
        return new LicenseIssuingInstancesPage();
    }

    /**
     * @return the instances
     */
    public TableLayoutElement getInstances()
    {
        return new LiveDataElement("licensing-instances").getTableLayout();
    }
}
