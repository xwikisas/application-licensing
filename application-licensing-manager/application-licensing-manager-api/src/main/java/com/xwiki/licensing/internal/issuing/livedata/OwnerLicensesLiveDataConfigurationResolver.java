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
import org.xwiki.livedata.LiveDataConfiguration;
import org.xwiki.livedata.LiveDataConfigurationResolver;
import org.xwiki.livedata.LiveDataEntryDescriptor;
import org.xwiki.livedata.LiveDataMeta;
import org.xwiki.livedata.LiveDataPaginationConfiguration;
import org.xwiki.livedata.internal.JSONMerge;

/**
 * The default configuration of the {@link OwnerLicensesLiveDataSource}. The configuration of the Live Data macro is
 * merged on top of it.
 *
 * @version $Id$
 * @since 1.34
 */
@Component
@Singleton
@Named(OwnerLicensesLiveDataSource.ID)
public class OwnerLicensesLiveDataConfigurationResolver implements LiveDataConfigurationResolver<LiveDataConfiguration>
{
    private final JSONMerge jsonMerge = new JSONMerge();

    @Inject
    private OwnerLicensesLiveDataProperties properties;

    @Override
    public LiveDataConfiguration resolve(LiveDataConfiguration input)
    {
        LiveDataEntryDescriptor entryDescriptor = new LiveDataEntryDescriptor();
        entryDescriptor.setIdProperty(OwnerLicensesLiveDataSource.LICENSE_ID);
        LiveDataPaginationConfiguration pagination = new LiveDataPaginationConfiguration();
        pagination.setShowPageSizeDropdown(true);
        LiveDataMeta meta = new LiveDataMeta();
        meta.setEntryDescriptor(entryDescriptor);
        meta.setPagination(pagination);
        meta.setPropertyDescriptors(this.properties.getPropertyDescriptors());
        LiveDataConfiguration defaultConfiguration = new LiveDataConfiguration();
        defaultConfiguration.setId(input.getId());
        defaultConfiguration.setMeta(meta);
        return this.jsonMerge.merge(defaultConfiguration, input);
    }
}
