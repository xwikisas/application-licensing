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
package com.xwiki.licensing.internal.issuing.livedata;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.livedata.LiveDataEntryStore;
import org.xwiki.livedata.LiveDataPropertyDescriptorStore;
import org.xwiki.livedata.LiveDataSource;

/**
 * The licenses of the current user's instances, one entry per license, for the account owner's store page
 * ({@code License.API.WebHome}). Only the instances of the current user are listed, and only while the current user
 * has an enabled policy.
 *
 * @version $Id$
 * @since 1.34
 */
@Component
@Singleton
@Named(OwnerLicensesLiveDataSource.ID)
public class OwnerLicensesLiveDataSource implements LiveDataSource
{
    /**
     * The id of this source.
     */
    public static final String ID = "licensingOwnerLicenses";

    /**
     * The license id, which identifies the entries.
     */
    public static final String LICENSE_ID = "licenseId";

    /**
     * The instance id.
     */
    public static final String INSTANCE_ID = "instanceId";

    /**
     * The environment of the instance.
     */
    public static final String ENVIRONMENT = "environment";

    /**
     * The products of the instance.
     */
    public static final String PRODUCTS = "products";

    /**
     * The domain of the instance.
     */
    public static final String DOMAIN = "domain";

    /**
     * The licensed feature.
     */
    public static final String FEATURE_ID = "featureId";

    /**
     * The license type.
     */
    public static final String TYPE = "type";

    /**
     * The maximum number of users.
     */
    public static final String MAX_USER_COUNT = "maxUserCount";

    /**
     * The issue date.
     */
    public static final String ISSUE_DATE = "issueDate";

    /**
     * The expiration date.
     */
    public static final String EXPIRATION_DATE = "expirationDate";

    /**
     * Whether the license is active or expired.
     */
    public static final String STATUS = "status";

    /**
     * The actions on the license and its instance (HTML).
     */
    public static final String ACTIONS = "actions";

    @Inject
    @Named(ID)
    private LiveDataEntryStore entryStore;

    @Inject
    @Named(ID)
    private LiveDataPropertyDescriptorStore propertyStore;

    @Override
    public LiveDataEntryStore getEntries()
    {
        return this.entryStore;
    }

    @Override
    public LiveDataPropertyDescriptorStore getProperties()
    {
        return this.propertyStore;
    }
}
