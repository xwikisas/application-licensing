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
package com.xwiki.licensing.internal.issuing;

import java.time.Duration;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;

import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.IssueRequest;
import com.xwiki.licensing.manager.rest.model.IssueResponse;

/**
 * The responses of the requests an account sent in the last {@link #WINDOW}, so that the same request sent again (a
 * retry after a timeout, a double click) gets the licenses already issued instead of new ones. Two requests are the
 * same when all their fields are equal. A response is forgotten once a later request of the account issues licenses for
 * one of its instances, since it no longer describes them. Kept in memory: a restart of the store forgets them.
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = RecentIssuances.class)
@Singleton
public class RecentIssuances
{
    /**
     * How long a response is replayed. Longer than the usual client timeouts, short enough that two deliberate
     * identical requests are rare.
     */
    public static final Duration WINDOW = Duration.ofMinutes(5);

    /**
     * Writes the request fields in alphabetical order.
     */
    private static final ObjectMapper REQUEST_MAPPER =
        JsonMapper.builder().enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY).build();

    private final Map<DocumentReference, Map<String, Issuance>> issuances = new HashMap<>();

    private static final class Issuance
    {
        private final IssueResponse response;

        private final long time;

        Issuance(IssueResponse response, long time)
        {
            this.response = response;
            this.time = time;
        }
    }

    /**
     * @param account the calling account
     * @param request the request, validated
     * @param now the current date
     * @return the response to the same request of the account in the last {@link #WINDOW}, marked as replayed, or
     *     empty
     */
    public synchronized Optional<IssueResponse> find(DocumentReference account, IssueRequest request, Date now)
    {
        Map<String, Issuance> accountIssuances = this.issuances.get(account);
        if (accountIssuances == null) {
            return Optional.empty();
        }
        removeExpired(account, accountIssuances, now);
        Issuance issuance = accountIssuances.get(getKey(request));
        if (issuance == null) {
            return Optional.empty();
        }
        IssueResponse replay = new IssueResponse();
        replay.setInstances(issuance.response.getInstances());
        replay.setReplayed(true);
        return Optional.of(replay);
    }

    /**
     * Remembers the response to a request that issued licenses.
     *
     * @param account the calling account
     * @param request the request, validated
     * @param response the response
     * @param now the current date
     */
    public synchronized void add(DocumentReference account, IssueRequest request, IssueResponse response, Date now)
    {
        Map<String, Issuance> accountIssuances = this.issuances.get(account);
        if (accountIssuances != null) {
            removeExpired(account, accountIssuances, now);
        }
        accountIssuances = this.issuances.computeIfAbsent(account, a -> new LinkedHashMap<>());
        // The earlier responses about the same instances are out of date: a renewal or a promotion changed them. The
        // request of such a response is checked again if it is sent again.
        Set<String> instanceIds = getInstanceIds(response);
        accountIssuances.values()
            .removeIf(issuance -> !Collections.disjoint(getInstanceIds(issuance.response), instanceIds));
        String key = getKey(request);
        // Re-inserted, so that the entries stay in time order.
        accountIssuances.remove(key);
        accountIssuances.put(key, new Issuance(response, now.getTime()));
    }

    private void removeExpired(DocumentReference account, Map<String, Issuance> accountIssuances, Date now)
    {
        long oldest = now.getTime() - WINDOW.toMillis();
        Iterator<Issuance> iterator = accountIssuances.values().iterator();
        while (iterator.hasNext() && iterator.next().time <= oldest) {
            iterator.remove();
        }
        if (accountIssuances.isEmpty()) {
            this.issuances.remove(account);
        }
    }

    private static Set<String> getInstanceIds(IssueResponse response)
    {
        return response.getInstances().stream().map(InstanceLicenses::getInstanceId).collect(Collectors.toSet());
    }

    /**
     * @return the request fields as JSON, in a fixed order, so that equal requests give the same text
     */
    private static String getKey(IssueRequest request)
    {
        return REQUEST_MAPPER.valueToTree(request).toString();
    }
}
