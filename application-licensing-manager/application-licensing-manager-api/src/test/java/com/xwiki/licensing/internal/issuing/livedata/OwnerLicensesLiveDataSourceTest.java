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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.livedata.LiveData;
import org.xwiki.livedata.LiveDataConfiguration;
import org.xwiki.livedata.LiveDataConfigurationResolver;
import org.xwiki.livedata.LiveDataException;
import org.xwiki.livedata.LiveDataPropertyDescriptor;
import org.xwiki.livedata.LiveDataQuery;
import org.xwiki.livedata.LiveDataQuery.Constraint;
import org.xwiki.livedata.LiveDataQuery.Filter;
import org.xwiki.livedata.LiveDataQuery.SortEntry;
import org.xwiki.livedata.LiveDataSource;
import org.xwiki.localization.ContextualLocalizationManager;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.test.annotation.ComponentList;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectComponentManager;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.test.mockito.MockitoComponentManager;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xwiki.licensing.internal.issuing.ApiConfiguration;
import com.xwiki.licensing.internal.issuing.OwnerLicenses;
import com.xwiki.licensing.manager.IssuingException;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.LicenseKey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OwnerLicensesLiveDataSource} and the components behind it.
 *
 * @version $Id$
 */
@ComponentTest
@ComponentList({ OwnerLicensesLiveDataSource.class, OwnerLicensesLiveDataEntryStore.class,
    OwnerLicensesLiveDataPropertyDescriptorStore.class, OwnerLicensesLiveDataConfigurationResolver.class,
    OwnerLicensesLiveDataProperties.class, OwnerLicenseRows.class })
class OwnerLicensesLiveDataSourceTest
{
    private static final String PROD_ID = "11111111-0000-4000-8000-000000000001";

    private static final String TEST_ID = "11111111-0000-4000-8000-000000000002";

    private static final String PRO = "a0000000-0000-4000-8000-000000000001";

    private static final String INJECTOR = "a0000000-0000-4000-8000-000000000002";

    private static final String TRIAL = "a0000000-0000-4000-8000-000000000003";

    private static final long DAY = 24 * 3600 * 1000L;

    private static final long NOW = System.currentTimeMillis();

    private static final DocumentReference OWNER_PAGE =
        new DocumentReference("xwiki", List.of("License", "API"), "WebHome");

    @InjectComponentManager
    private MockitoComponentManager componentManager;

    @MockComponent
    private OwnerLicenses ownerLicenses;

    @MockComponent
    private ContextualLocalizationManager l10n;

    @MockComponent
    private ApiConfiguration configuration;

    @MockComponent
    private Provider<XWikiContext> contextProvider;

    private LiveDataSource source;

    @BeforeEach
    void setUp() throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.contextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);
        when(xwiki.formatDate(any(Date.class), isNull(), eq(xcontext)))
            .thenAnswer(invocation -> "D" + ((Date) invocation.getArgument(0)).getTime());
        when(xwiki.getURL(eq(OWNER_PAGE), anyString(), anyString(), any(), eq(xcontext))).thenAnswer(
            invocation -> String.format("/%s?%s#%s", invocation.getArgument(1), invocation.getArgument(2),
                invocation.getArgument(3)));
        when(this.configuration.getMainWiki()).thenReturn(new WikiReference("xwiki"));
        when(this.l10n.getTranslationPlain(anyString())).thenAnswer(invocation -> "T:" + invocation.getArgument(0));

        InstanceLicenses prod = instance(PROD_ID, "prod", "wiki.example.com",
            license(PRO, "com.xwiki.pro:xwiki-pro-ui", "PAID", 100L, 2, 300),
            license(INJECTOR, "com.xwiki:injector", "PAID", -1L, 400, -1));
        InstanceLicenses test = instance(TEST_ID, "test", null,
            license(TRIAL, "com.xwiki.pro:xwiki-pro-ui", "TRIAL", null, 1, 30));
        when(this.ownerLicenses.listWithoutKeys()).thenReturn(List.of(prod, test));

        this.source = this.componentManager.getInstance(LiveDataSource.class, OwnerLicensesLiveDataSource.ID);
    }

    @Test
    void entries() throws Exception
    {
        LiveData liveData = get(new LiveDataQuery());

        assertEquals(3, liveData.getCount());
        Map<String, Object> pro = liveData.getEntries().get(0);
        assertEquals(PRO, pro.get("licenseId"));
        assertEquals(PROD_ID, pro.get("instanceId"));
        assertEquals("prod", pro.get("environment"));
        assertEquals("bundle, extra", pro.get("products"));
        assertEquals("wiki.example.com", pro.get("domain"));
        assertEquals("com.xwiki.pro:xwiki-pro-ui", pro.get("featureId"));
        assertEquals("PAID", pro.get("type"));
        assertEquals("100", pro.get("maxUserCount"));
        assertEquals("D" + date(-2).getTime(), pro.get("issueDate"));
        assertEquals("D" + date(300).getTime(), pro.get("expirationDate"));
        assertEquals("T:licensing.api.owner.status.active", pro.get("status"));
        assertEquals("<a class=\"btn btn-default btn-xs\" href=\"/get?action=download&#38;licenseId=" + PRO
            + "#null\">T:licensing.api.owner.download</a> "
            + "<button type=\"button\" class=\"btn btn-default btn-xs licensing-copy-keys\" data-instance-id=\""
            + PROD_ID + "\">T:licensing.api.owner.copyKeys</button> "
            + "<a class=\"btn btn-default btn-xs\" href=\"/view?renew=" + PROD_ID
            + "#licensing-issue\">T:licensing.api.owner.renew</a>", pro.get("actions"));

        Map<String, Object> injector = liveData.getEntries().get(1);
        assertEquals("T:licensing.api.owner.unlimited", injector.get("maxUserCount"));
        assertEquals("T:licensing.api.owner.status.expired", injector.get("status"));

        Map<String, Object> trial = liveData.getEntries().get(2);
        assertEquals("T:licensing.api.owner.unlimited", trial.get("maxUserCount"));
        assertEquals(null, trial.get("domain"));
        // A license record without an issue date.
        assertEquals("", trial.get("issueDate"));
    }

    @Test
    void filter() throws Exception
    {
        assertEquals(List.of(PRO, INJECTOR), ids(filter("environment", true, constraint("prod", "equals"))));
        assertEquals(List.of(INJECTOR), ids(filter("status", true, constraint("expired", "equals"))));
        // The displayed value matches too, case-insensitively.
        assertEquals(List.of(INJECTOR, TRIAL),
            ids(filter("maxUserCount", true, constraint("T:LICENSING.API.OWNER.UNLIMITED", "equals"))));
        // Without an operator, the value is contained.
        assertEquals(List.of(PRO, INJECTOR), ids(filter("domain", true, new Constraint("EXAMPLE"))));
        assertEquals(List.of(PRO, TRIAL), ids(filter("featureId", true, constraint("com.xwiki.pro", "startsWith"))));
        assertEquals(List.of(TRIAL), ids(filter("domain", true, constraint(null, "empty"))));
        // All the constraints, or any of them.
        assertEquals(List.of(PRO, INJECTOR),
            ids(filter("domain", true, constraint("example", "contains"), constraint("wiki", "startsWith"))));
        assertEquals(List.of(),
            ids(filter("domain", true, constraint("example", "contains"), constraint("other", "contains"))));
        assertEquals(List.of(INJECTOR, TRIAL),
            ids(filter("licenseId", false, constraint(INJECTOR, "equals"), constraint(TRIAL, "equals"))));
        // Empty values and unknown properties are ignored.
        assertEquals(3, ids(filter("domain", true, constraint("", "contains"))).size());
        assertEquals(3, ids(filter("unknown", true, constraint("x", "equals"))).size());
        // Two filters must both match.
        LiveDataQuery query = new LiveDataQuery();
        query.setFilters(List.of(filter("environment", true, constraint("prod", "equals")),
            filter("status", true, constraint("active", "equals"))));
        assertEquals(List.of(PRO), ids(query));
    }

    @Test
    void sort() throws Exception
    {
        assertEquals(List.of(PRO, INJECTOR, TRIAL), ids(sort(new SortEntry("maxUserCount"))));
        assertEquals(List.of(PRO, TRIAL, INJECTOR), ids(sort(new SortEntry("expirationDate", true))));
        // The rows without a value come last, in both directions; then by expiration date.
        assertEquals(List.of(INJECTOR, PRO, TRIAL),
            ids(sort(new SortEntry("domain"), new SortEntry("expirationDate"))));
        assertEquals(List.of(PRO, INJECTOR, TRIAL), ids(sort(new SortEntry("issueDate", true))));
    }

    @Test
    void paginate() throws Exception
    {
        LiveDataQuery query = new LiveDataQuery();
        query.setOffset(1L);
        query.setLimit(1);

        LiveData liveData = get(query);

        assertEquals(3, liveData.getCount());
        assertEquals(List.of(INJECTOR), liveData.getEntries().stream().map(entry -> entry.get("licenseId"))
            .collect(Collectors.toList()));

        query.setOffset(-5L);
        query.setLimit(-1);
        assertEquals(3, get(query).getEntries().size());
    }

    @Test
    void noEnabledPolicy() throws Exception
    {
        IssuingException error = new IssuingException(403, "policyDisabled", "The policy is disabled.");
        when(this.ownerLicenses.listWithoutKeys()).thenThrow(error);

        LiveDataException exception = assertThrows(LiveDataException.class, () -> get(new LiveDataQuery()));

        assertEquals("The policy is disabled.", exception.getMessage());
        assertSame(error, exception.getCause());
        assertTrue(this.source.getEntries().get(PRO).isEmpty());
    }

    @Test
    void properties() throws Exception
    {
        List<String> ids = this.source.getProperties().get().stream().map(LiveDataPropertyDescriptor::getId)
            .collect(Collectors.toList());

        assertEquals(List.of("licenseId", "instanceId", "environment", "products", "domain", "featureId", "type",
            "maxUserCount", "issueDate", "expirationDate", "status", "actions"), ids);
    }

    @Test
    void configuration() throws Exception
    {
        LiveDataConfigurationResolver<LiveDataConfiguration> resolver = this.componentManager.getInstance(
            new DefaultParameterizedType(null, LiveDataConfigurationResolver.class, LiveDataConfiguration.class),
            OwnerLicensesLiveDataSource.ID);
        LiveDataConfiguration input = new LiveDataConfiguration();
        input.setId("licenses");
        input.setQuery(new LiveDataQuery());
        input.getQuery().setLimit(25);

        LiveDataConfiguration configuration = resolver.resolve(input);

        assertEquals("licenses", configuration.getId());
        assertEquals(25, configuration.getQuery().getLimit());
        assertEquals("licenseId", configuration.getMeta().getEntryDescriptor().getIdProperty());
        assertTrue(configuration.getMeta().getPagination().getShowPageSizeDropdown());
        List<LiveDataPropertyDescriptor> descriptors = new ArrayList<>(configuration.getMeta()
            .getPropertyDescriptors());
        assertEquals(12, descriptors.size());
        LiveDataPropertyDescriptor licenseId = descriptors.get(0);
        assertEquals(false, licenseId.isVisible());
        assertEquals("T:license.licenseId", licenseId.getName());
        LiveDataPropertyDescriptor status = descriptors.get(10);
        assertEquals("list", status.getFilter().getId());
        assertEquals("equals", status.getFilter().getDefaultOperator());
        assertEquals(List.of(Map.of("value", "active", "label", "T:licensing.api.owner.status.active"),
            Map.of("value", "expired", "label", "T:licensing.api.owner.status.expired")),
            status.getFilter().getParameters().get("options"));
        LiveDataPropertyDescriptor actions = descriptors.get(11);
        assertEquals("html", actions.getDisplayer().getId());
        assertEquals(false, actions.isSortable());
        assertEquals(false, actions.isFilterable());
    }

    private LiveData get(LiveDataQuery query) throws LiveDataException
    {
        return this.source.getEntries().get(query);
    }

    private List<String> ids(Filter filter) throws LiveDataException
    {
        LiveDataQuery query = new LiveDataQuery();
        query.setFilters(List.of(filter));
        return ids(query);
    }

    private List<String> ids(LiveDataQuery query) throws LiveDataException
    {
        return get(query).getEntries().stream().map(entry -> (String) entry.get("licenseId"))
            .collect(Collectors.toList());
    }

    private static LiveDataQuery sort(SortEntry... entries)
    {
        LiveDataQuery query = new LiveDataQuery();
        query.setSort(List.of(entries));
        return query;
    }

    private static Filter filter(String property, boolean matchAll, Constraint... constraints)
    {
        Filter filter = new Filter();
        filter.setProperty(property);
        filter.setMatchAll(matchAll);
        filter.getConstraints().addAll(List.of(constraints));
        return filter;
    }

    private static Constraint constraint(Object value, String operator)
    {
        return new Constraint(value, operator);
    }

    private static Date date(long days)
    {
        return new Date(NOW + days * DAY);
    }

    private static InstanceLicenses instance(String instanceId, String environment, String domain,
        LicenseKey... licenses)
    {
        InstanceLicenses instance = new InstanceLicenses();
        instance.setInstanceId(instanceId);
        instance.setEnvironment(environment);
        instance.setProducts(List.of("bundle", "extra"));
        instance.setDomain(domain);
        instance.setLicenses(List.of(licenses));
        return instance;
    }

    private static LicenseKey license(String licenseId, String featureId, String type, Long maxUserCount,
        long issuedDaysAgo, long expiresInDays)
    {
        LicenseKey license = new LicenseKey();
        license.setLicenseId(licenseId);
        license.setFeatureId(featureId);
        license.setType(type);
        license.setMaxUserCount(maxUserCount);
        license.setIssueDate(TRIAL.equals(licenseId) ? null : format(date(-issuedDaysAgo)));
        license.setExpirationDate(format(date(expiresInDays)));
        return license;
    }

    private static String format(Date date)
    {
        return Instant.ofEpochMilli(date.getTime()).toString();
    }
}
