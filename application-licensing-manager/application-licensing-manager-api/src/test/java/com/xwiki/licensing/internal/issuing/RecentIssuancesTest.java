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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;

import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.IssueRequest;
import com.xwiki.licensing.manager.rest.model.IssueResponse;
import com.xwiki.licensing.manager.rest.model.LicenseeDetails;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link RecentIssuances}.
 *
 * @version $Id$
 */
class RecentIssuancesTest
{
    private static final DocumentReference ACCOUNT = new DocumentReference("xwiki", "XWiki", "partner");

    private static final DocumentReference OTHER_ACCOUNT = new DocumentReference("xwiki", "XWiki", "other");

    private static final long NOW = 1_800_000_000_000L;

    private final RecentIssuances issuances = new RecentIssuances();

    private final IssueResponse response = response("11111111-0000-4000-8000-000000000001");

    @Test
    void findTheSameRequest()
    {
        this.issuances.add(ACCOUNT, request("wiki.example.com"), this.response, new Date(NOW));

        // Another object with the same fields.
        Optional<IssueResponse> replay = this.issuances.find(ACCOUNT, request("wiki.example.com"), at(60));

        assertTrue(replay.isPresent());
        assertTrue(replay.get().getReplayed());
        assertSame(this.response.getInstances(), replay.get().getInstances());
        // The remembered response itself isn't changed.
        assertNull(this.response.getReplayed());
    }

    @Test
    void findOnlyTheSameRequestOfTheSameAccount()
    {
        this.issuances.add(ACCOUNT, request("wiki.example.com"), this.response, new Date(NOW));

        assertEquals(Optional.empty(), this.issuances.find(ACCOUNT, request("other.example.com"), at(1)));
        assertEquals(Optional.empty(), this.issuances.find(OTHER_ACCOUNT, request("wiki.example.com"), at(1)));

        IssueRequest withLicensee = request("wiki.example.com");
        withLicensee.setLicensee(new LicenseeDetails());
        assertEquals(Optional.empty(), this.issuances.find(ACCOUNT, withLicensee, at(1)));
    }

    @Test
    void findWithinTheWindowOnly()
    {
        long window = RecentIssuances.WINDOW.toSeconds();
        this.issuances.add(ACCOUNT, request("first.example.com"), this.response, new Date(NOW));
        this.issuances.add(ACCOUNT, request("second.example.com"), response("11111111-0000-4000-8000-000000000002"),
            at(window / 2));

        assertTrue(this.issuances.find(ACCOUNT, request("first.example.com"), at(window - 1)).isPresent());
        assertEquals(Optional.empty(), this.issuances.find(ACCOUNT, request("first.example.com"), at(window)));
        assertTrue(this.issuances.find(ACCOUNT, request("second.example.com"), at(window)).isPresent());
        assertEquals(Optional.empty(), this.issuances.find(ACCOUNT, request("second.example.com"), at(2 * window)));

        // Remembered again from a new issuance.
        this.issuances.add(ACCOUNT, request("first.example.com"), this.response, at(2 * window));
        assertTrue(this.issuances.find(ACCOUNT, request("first.example.com"), at(2 * window + 1)).isPresent());
    }

    @Test
    void forgetWhenTheInstanceChanges()
    {
        String first = "11111111-0000-4000-8000-000000000001";
        String second = "11111111-0000-4000-8000-000000000002";
        String third = "11111111-0000-4000-8000-000000000003";
        this.issuances.add(ACCOUNT, request("renewal"), response(first, second), new Date(NOW));
        this.issuances.add(ACCOUNT, request("other"), response(third), at(1));

        // Another instance: the renewal is still replayed.
        assertTrue(this.issuances.find(ACCOUNT, request("renewal"), at(2)).isPresent());

        // A promotion of one of its instances: the renewal no longer describes it.
        this.issuances.add(ACCOUNT, request("promotion"), response(second), at(3));
        assertEquals(Optional.empty(), this.issuances.find(ACCOUNT, request("renewal"), at(4)));
        assertTrue(this.issuances.find(ACCOUNT, request("other"), at(4)).isPresent());
        assertTrue(this.issuances.find(ACCOUNT, request("promotion"), at(4)).isPresent());
    }

    private static Date at(long seconds)
    {
        return new Date(NOW + seconds * 1000);
    }

    private static IssueRequest request(String domain)
    {
        IssueRequest request = new IssueRequest();
        request.setProduct("bundle");
        request.setEnvironment("prod");
        request.setDomain(domain);
        request.setMaxUserCount(500L);
        return request;
    }

    private static IssueResponse response(String... instanceIds)
    {
        List<InstanceLicenses> instances = new ArrayList<>();
        for (String instanceId : instanceIds) {
            InstanceLicenses instance = new InstanceLicenses();
            instance.setInstanceId(instanceId);
            instances.add(instance);
        }
        IssueResponse response = new IssueResponse();
        response.setInstances(instances);
        return response;
    }
}
