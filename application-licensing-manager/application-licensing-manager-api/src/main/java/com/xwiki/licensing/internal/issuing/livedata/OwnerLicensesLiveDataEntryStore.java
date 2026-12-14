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

import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.livedata.LiveData;
import org.xwiki.livedata.LiveDataEntryStore;
import org.xwiki.livedata.LiveDataException;
import org.xwiki.livedata.LiveDataQuery;

import com.xwiki.licensing.internal.issuing.OwnerLicenses;
import com.xwiki.licensing.internal.issuing.livedata.OwnerLicenseRows.Row;
import com.xwiki.licensing.manager.IssuingException;

/**
 * The entries of the {@link OwnerLicensesLiveDataSource}: the licenses of the current user's instances, filtered,
 * sorted and paginated in memory (an account has at most a few hundred instances).
 *
 * @version $Id$
 * @since 1.34
 */
@Component
@Singleton
@Named(OwnerLicensesLiveDataSource.ID)
public class OwnerLicensesLiveDataEntryStore implements LiveDataEntryStore
{
    private static final int DEFAULT_LIMIT = 15;

    private static final String EMPTY = "empty";

    @Inject
    private OwnerLicenses ownerLicenses;

    @Inject
    private OwnerLicenseRows rows;

    @Override
    public Optional<Map<String, Object>> get(Object entryId)
    {
        return Optional.empty();
    }

    @Override
    public LiveData get(LiveDataQuery query) throws LiveDataException
    {
        List<Row> allRows;
        try {
            allRows = this.rows.getRows(this.ownerLicenses.listWithoutKeys(), new Date());
        } catch (IssuingException e) {
            throw new LiveDataException(e.getMessage(), e);
        }
        List<Row> matching = allRows.stream().filter(row -> matches(row, query.getFilters()))
            .sorted(getComparator(query.getSort())).collect(Collectors.toList());
        long offset = query.getOffset() != null ? Math.max(0, query.getOffset()) : 0;
        int limit = query.getLimit() != null && query.getLimit() >= 0 ? query.getLimit() : DEFAULT_LIMIT;

        LiveData liveData = new LiveData();
        liveData.setCount(matching.size());
        matching.stream().skip(offset).limit(limit).map(Row::getEntry).forEach(liveData.getEntries()::add);
        return liveData;
    }

    private static boolean matches(Row row, List<LiveDataQuery.Filter> filters)
    {
        if (filters != null) {
            for (LiveDataQuery.Filter filter : filters) {
                if (!matches(row, filter)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean matches(Row row, LiveDataQuery.Filter filter)
    {
        List<LiveDataQuery.Constraint> constraints = filter.getConstraints().stream()
            .filter(constraint -> constraint.getValue() != null && !constraint.getValue().toString().isEmpty()
                || EMPTY.equals(constraint.getOperator()))
            .collect(Collectors.toList());
        if (constraints.isEmpty() || !row.getEntry().containsKey(filter.getProperty())) {
            return true;
        }
        if (filter.isMatchAll()) {
            return constraints.stream().allMatch(constraint -> matches(row, filter.getProperty(), constraint));
        }
        return constraints.stream().anyMatch(constraint -> matches(row, filter.getProperty(), constraint));
    }

    private static boolean matches(Row row, String property, LiveDataQuery.Constraint constraint)
    {
        String displayed = normalize(row.getEntry().get(property));
        Object rawValue = row.getValue(property);
        String raw = rawValue != null ? normalize(rawValue) : displayed;
        String value = normalize(constraint.getValue());
        String operator = constraint.getOperator() != null ? constraint.getOperator() : "contains";
        switch (operator) {
            case "equals":
                return raw.equals(value) || displayed.equals(value);
            case "startsWith":
                return raw.startsWith(value) || displayed.startsWith(value);
            case EMPTY:
                return displayed.isEmpty();
            default:
                return raw.contains(value) || displayed.contains(value);
        }
    }

    private static String normalize(Object value)
    {
        return value != null ? value.toString().trim().toLowerCase(Locale.ROOT) : "";
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Comparator<Row> getComparator(List<LiveDataQuery.SortEntry> sort)
    {
        Comparator<Row> comparator = (left, right) -> 0;
        if (sort != null) {
            for (LiveDataQuery.SortEntry entry : sort) {
                // Each property holds values of one type. The rows without a value come last, in both directions.
                Comparator<Comparable> order = entry.isDescending() ? Comparator.reverseOrder()
                    : Comparator.naturalOrder();
                comparator = comparator.thenComparing(row -> row.getValue(entry.getProperty()),
                    Comparator.nullsLast(order));
            }
        }
        return comparator;
    }
}
