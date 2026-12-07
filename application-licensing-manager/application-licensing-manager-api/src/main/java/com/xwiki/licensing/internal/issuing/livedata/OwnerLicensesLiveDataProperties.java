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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.livedata.LiveDataPropertyDescriptor;
import org.xwiki.livedata.LiveDataPropertyDescriptor.DisplayerDescriptor;
import org.xwiki.livedata.LiveDataPropertyDescriptor.FilterDescriptor;
import org.xwiki.localization.ContextualLocalizationManager;

import com.xwiki.licensing.internal.issuing.Environment;

import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.ACTIONS;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.DOMAIN;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.ENVIRONMENT;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.EXPIRATION_DATE;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.FEATURE_ID;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.INSTANCE_ID;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.ISSUE_DATE;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.LICENSE_ID;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.MAX_USER_COUNT;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.PRODUCTS;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.STATUS;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.TYPE;

/**
 * The properties of the {@link OwnerLicensesLiveDataSource}: how they are named, displayed and filtered.
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = OwnerLicensesLiveDataProperties.class)
@Singleton
public class OwnerLicensesLiveDataProperties
{
    /**
     * The value of {@link OwnerLicensesLiveDataSource#STATUS} for an unexpired license.
     */
    public static final String ACTIVE = "active";

    /**
     * The value of {@link OwnerLicensesLiveDataSource#STATUS} for an expired license.
     */
    public static final String EXPIRED = "expired";

    private static final String VALUE = "value";

    private static final String LABEL = "label";

    @Inject
    private ContextualLocalizationManager l10n;

    /**
     * @return the property descriptors of the source
     */
    public List<LiveDataPropertyDescriptor> getPropertyDescriptors()
    {
        List<LiveDataPropertyDescriptor> descriptors = new ArrayList<>();
        LiveDataPropertyDescriptor licenseId = text(LICENSE_ID, "license.licenseId");
        licenseId.setVisible(false);
        descriptors.add(licenseId);
        descriptors.add(text(INSTANCE_ID, "licensing.api.instanceId"));
        List<Map<String, String>> environments = new ArrayList<>();
        for (Environment environment : Environment.values()) {
            environments.add(option(environment.getValue(), environment.getValue()));
        }
        descriptors.add(list(ENVIRONMENT, "licensing.api.environment", environments));
        descriptors.add(text(PRODUCTS, "licensing.api.products"));
        descriptors.add(text(DOMAIN, "licensing.api.domain"));
        descriptors.add(text(FEATURE_ID, "license.featureId"));
        descriptors.add(text(TYPE, "license.type"));
        descriptors.add(text(MAX_USER_COUNT, "license.maxUserCount"));
        descriptors.add(text(ISSUE_DATE, "license.issueDate"));
        descriptors.add(text(EXPIRATION_DATE, "license.expirationDate"));
        descriptors.add(
            list(STATUS, "licensing.api.owner.status", List.of(statusOption(ACTIVE), statusOption(EXPIRED))));
        LiveDataPropertyDescriptor actions = text(ACTIONS, "licensing.api.owner.actions");
        actions.setSortable(false);
        actions.setFilterable(false);
        actions.setDisplayer(new DisplayerDescriptor("html"));
        descriptors.add(actions);
        return descriptors;
    }

    private Map<String, String> statusOption(String status)
    {
        return option(status, this.l10n.getTranslationPlain("licensing.api.owner.status." + status));
    }

    private static Map<String, String> option(String value, String label)
    {
        return Map.of(VALUE, value, LABEL, label);
    }

    private LiveDataPropertyDescriptor text(String id, String translationKey)
    {
        LiveDataPropertyDescriptor descriptor = new LiveDataPropertyDescriptor();
        descriptor.setId(id);
        descriptor.setName(this.l10n.getTranslationPlain(translationKey));
        descriptor.setType("String");
        descriptor.setVisible(true);
        descriptor.setEditable(false);
        descriptor.setSortable(true);
        descriptor.setFilterable(true);
        return descriptor;
    }

    private LiveDataPropertyDescriptor list(String id, String translationKey, List<Map<String, String>> options)
    {
        LiveDataPropertyDescriptor descriptor = text(id, translationKey);
        FilterDescriptor filter = new FilterDescriptor("list");
        filter.setDefaultOperator("equals");
        filter.setParameter("options", options);
        descriptor.setFilter(filter);
        return descriptor;
    }
}
