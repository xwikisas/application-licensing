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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;

import com.xwiki.licensing.manager.IssuingException;
import com.xwiki.licensing.manager.LicenseIssuingService;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.IssueRequest;
import com.xwiki.licensing.manager.rest.model.IssueResponse;
import com.xwiki.licensing.manager.rest.model.LicenseKey;
import com.xwiki.licensing.manager.rest.model.LicenseList;
import com.xwiki.licensing.manager.rest.model.PolicyView;

/**
 * Default {@link LicenseIssuingService} (spec 5.1). The requests of an account are served one at a time, so that two
 * concurrent requests can't both pass the rate limit or both create the same instance. A request identical to one the
 * account sent in the last few minutes gets the same licenses back (see {@link RecentIssuances}).
 *
 * @version $Id$
 * @since 1.34
 */
@Component
@Singleton
public class DefaultLicenseIssuingService implements LicenseIssuingService
{
    private final Map<DocumentReference, ReentrantLock> locks = new ConcurrentHashMap<>();

    @Inject
    private PolicyValidator validator;

    @Inject
    private UsageCounter usageCounter;

    @Inject
    private VolumeLimits volumeLimits;

    @Inject
    private IssuingAlerts alerts;

    @Inject
    private LicenseFactory licenseFactory;

    @Inject
    private IssuanceWriter writer;

    @Inject
    private LicenseViews views;

    @Inject
    private RecentIssuances recentIssuances;

    @Override
    public IssueResponse issue(DocumentReference account, IssueRequest request) throws IssuingException
    {
        IssuingPlan plan = this.validator.validate(account, request);
        this.validator.checkRecordAuthor();
        ReentrantLock lock = this.locks.computeIfAbsent(account, key -> new ReentrantLock());
        lock.lock();
        try {
            // The same request sent again shortly after (a retry after a timeout) gets the licenses already issued.
            // Checked under the lock, so that it also covers a retry sent while the first request was still served.
            Optional<IssueResponse> replay = this.recentIssuances.find(account, request, new Date());
            if (replay.isPresent()) {
                return replay.get();
            }
            this.validator.checkInstance(plan, account);
            Date issueDate = new Date();
            this.usageCounter.checkRateLimit(plan.getPolicy(), plan.getLicenseCount(), issueDate);
            List<VolumeAlert> volumeAlerts = this.volumeLimits.check(plan, issueDate);
            IssueResponse response = issue(account, plan, issueDate);
            this.recentIssuances.add(account, request, response, new Date());
            this.alerts.volumeLimitReached(plan.getPolicy(), volumeAlerts);
            return response;
        } finally {
            lock.unlock();
        }
    }

    private IssueResponse issue(DocumentReference account, IssuingPlan plan, Date issueDate) throws IssuingException
    {
        // Sign everything in memory first, so that a signing failure writes nothing.
        List<InstanceRecord> newInstances = new ArrayList<>();
        List<PendingLicense> pendingLicenses = new ArrayList<>();
        List<InstanceLicenses> instances = new ArrayList<>();
        List<InstanceRecord> records = getInstances(account, plan, issueDate);
        for (InstanceRecord instance : records) {
            if (!plan.isRenewal()) {
                newInstances.add(instance);
            }
            List<LicenseKey> licenses = new ArrayList<>();
            for (String featureId : plan.getFeatureIds()) {
                PendingLicense license =
                    this.licenseFactory.create(plan, instance.getInstanceId(), featureId, issueDate);
                pendingLicenses.add(license);
                licenses.add(LicenseViews.toLicenseKey(license.getRecord(), license.getKey()));
            }
            instances.add(LicenseViews.toInstanceLicenses(instance, licenses));
        }

        this.writer.write(newInstances, pendingLicenses, plan.isRenewal() ? getChangedInstance(plan, records.get(0))
            : null);

        IssueResponse response = new IssueResponse();
        response.setInstances(instances);
        return response;
    }

    /**
     * @return the new instances, or the renewed instance with its new values: the environment of the request (it
     *     differs on a promotion), the domain of the request if it has one, and the product of the request added
     */
    private List<InstanceRecord> getInstances(DocumentReference account, IssuingPlan plan, Date issueDate)
    {
        if (plan.isRenewal()) {
            InstanceRecord existing = plan.getExistingInstance();
            String domain = plan.getDomain() != null ? plan.getDomain() : existing.getDomain();
            List<String> products = new ArrayList<>(existing.getProducts());
            if (plan.isNewProduct()) {
                products.add(plan.getProduct().getId());
            }
            return List.of(new InstanceRecord(existing.getInstanceId(), existing.getAccount(), plan.getEnvironment(),
                domain, products, existing.getOrigin(), existing.getCreatedDate()));
        }
        List<InstanceRecord> instances = new ArrayList<>();
        for (int i = 0; i < plan.getCount(); i++) {
            String instanceId = plan.getInstanceId() != null ? plan.getInstanceId() : UUID.randomUUID().toString();
            instances.add(new InstanceRecord(instanceId, account, plan.getEnvironment(), plan.getDomain(),
                List.of(plan.getProduct().getId()), InstanceRecord.Origin.API, issueDate));
        }
        return instances;
    }

    /**
     * @return the renewed instance with its new values if they differ from the stored ones, {@code null} otherwise
     */
    private static InstanceRecord getChangedInstance(IssuingPlan plan, InstanceRecord renewed)
    {
        InstanceRecord existing = plan.getExistingInstance();
        boolean changed = renewed.getEnvironment() != existing.getEnvironment()
            || !Objects.equals(renewed.getDomain(), existing.getDomain())
            || !renewed.getProducts().equals(existing.getProducts());
        return changed ? renewed : null;
    }

    @Override
    public LicenseList list(DocumentReference account, String instanceId, String environment, String product,
        boolean activeOnly, int start, int number) throws IssuingException
    {
        this.validator.getPolicy(account);
        return this.views.list(account, instanceId, environment, product, activeOnly, start, number);
    }

    @Override
    public LicenseKey get(DocumentReference account, String licenseId) throws IssuingException
    {
        this.validator.getPolicy(account);
        return this.views.get(account, licenseId);
    }

    @Override
    public PolicyView getPolicy(DocumentReference account) throws IssuingException
    {
        Policy policy = this.validator.getPolicy(account);
        Date now = new Date();
        return PolicyViews.toPolicyView(policy, this.usageCounter.countIssuances(account, now),
            this.volumeLimits.getUsage(policy, now));
    }
}
