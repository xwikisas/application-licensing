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

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.QueryException;

import com.xpn.xwiki.XWikiException;
import com.xwiki.licensing.LicenseId;
import com.xwiki.licensing.SignedLicense;
import com.xwiki.licensing.manager.IssuingException;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.LicenseKey;
import com.xwiki.licensing.manager.rest.model.LicenseList;

/**
 * Reads the licenses of an account's instances and turns them into the API model (spec 4.2 and 4.3).
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = LicenseViews.class)
@Singleton
public class LicenseViews
{
    /**
     * The number of instances in a page of {@code GET /licenses} when the request doesn't say.
     */
    public static final int DEFAULT_PAGE_SIZE = 100;

    /**
     * The largest page of {@code GET /licenses}.
     */
    public static final int MAX_PAGE_SIZE = 1000;

    private static final String READ_FAILED = "Failed to read the licenses of the account.";

    @Inject
    private Logger logger;

    @Inject
    private ApiConfiguration configuration;

    @Inject
    private InstanceRecordStore instanceRecordStore;

    @Inject
    private LicenseRecordStore licenseRecordStore;

    @Inject
    private GeneratedLicenseStore generatedLicenseStore;

    /**
     * @param account the calling account
     * @param instanceId only this instance, or {@code null}
     * @param environment only the instances of this environment ({@code prod} or {@code test}), or {@code null}
     * @param product only the instances of this product, or {@code null}
     * @param activeOnly whether to leave out the expired licenses
     * @param withKeys whether to read the license keys; without them, the {@code key} of each license is
     *     {@code null} and the {@code keys} and {@code expirationDate} of each instance are empty
     * @return the licenses of the account's instances
     * @throws IssuingException if the environment is invalid (400), or if the records can't be read
     */
    public List<InstanceLicenses> list(DocumentReference account, String instanceId, String environment,
        String product, boolean activeOnly, boolean withKeys) throws IssuingException
    {
        return toInstanceLicenses(getInstances(account, instanceId, environment, product), activeOnly, withKeys);
    }

    /**
     * Lists one page of the licenses of the account's instances, with their keys. The instances are in creation order.
     *
     * @param account the calling account
     * @param instanceId only this instance, or {@code null}
     * @param environment only the instances of this environment ({@code prod} or {@code test}), or {@code null}
     * @param product only the instances of this product, or {@code null}
     * @param activeOnly whether to leave out the expired licenses
     * @param start the index of the first instance of the page, from 0
     * @param number the maximum number of instances in the page, from 1 to {@link #MAX_PAGE_SIZE}
     * @return the page, with the number of instances that match the filters
     * @throws IssuingException if the environment or the page is invalid (400), or if the records can't be read
     */
    public LicenseList list(DocumentReference account, String instanceId, String environment, String product,
        boolean activeOnly, int start, int number) throws IssuingException
    {
        if (start < 0) {
            throw IssuingErrors.badRequest(IssuingErrors.INVALID_REQUEST, "The start must be 0 or more.");
        }
        if (number < 1 || number > MAX_PAGE_SIZE) {
            throw IssuingErrors.badRequest(IssuingErrors.INVALID_REQUEST,
                String.format("The number must be between 1 and %d.", MAX_PAGE_SIZE));
        }
        List<InstanceRecord> instances = getInstances(account, instanceId, environment, product);
        int from = Math.min(start, instances.size());
        int to = (int) Math.min((long) from + number, instances.size());

        LicenseList page = new LicenseList();
        page.setInstances(toInstanceLicenses(instances.subList(from, to), activeOnly, true));
        page.setTotal(instances.size());
        page.setStart(start);
        page.setNumber(number);
        return page;
    }

    private List<InstanceRecord> getInstances(DocumentReference account, String instanceId, String environment,
        String product) throws IssuingException
    {
        Environment filter = null;
        if (environment != null) {
            filter = Environment.fromValue(environment).orElseThrow(() -> IssuingErrors.badRequest(
                IssuingErrors.INVALID_REQUEST, "The environment must be [prod] or [test]."));
        }
        String wantedInstanceId = PolicyValidator.normalizeId(instanceId);
        try {
            List<InstanceRecord> instances = new ArrayList<>();
            for (InstanceRecord instance : this.instanceRecordStore.getInstances(account, filter, product)) {
                if (wantedInstanceId == null || wantedInstanceId.equals(instance.getInstanceId())) {
                    instances.add(instance);
                }
            }
            return instances;
        } catch (XWikiException | QueryException e) {
            throw IssuingErrors.internal(READ_FAILED, e);
        }
    }

    private List<InstanceLicenses> toInstanceLicenses(List<InstanceRecord> instances, boolean activeOnly,
        boolean withKeys) throws IssuingException
    {
        Date now = new Date();
        List<InstanceLicenses> result = new ArrayList<>();
        try {
            for (InstanceRecord instance : instances) {
                List<LicenseKey> licenses = new ArrayList<>();
                for (LicenseRecord licenseRecord : this.licenseRecordStore.getGenerated(instance)) {
                    if (!activeOnly || isActive(licenseRecord, now)) {
                        licenses.add(toLicenseKey(licenseRecord, withKeys ? getKey(licenseRecord) : null));
                    }
                }
                result.add(toInstanceLicenses(instance, licenses));
            }
        } catch (XWikiException | QueryException e) {
            throw IssuingErrors.internal(READ_FAILED, e);
        }
        return result;
    }

    /**
     * @param account the calling account
     * @param requestedLicenseId a license id, in any case
     * @return the license, if it belongs to one of the account's instances
     * @throws IssuingException 404 if the license doesn't exist or doesn't belong to one of the account's instances
     */
    public LicenseKey get(DocumentReference account, String requestedLicenseId) throws IssuingException
    {
        String notFound = String.format("No license [%s] among the licenses of the account.", requestedLicenseId);
        if (requestedLicenseId == null || !PolicyValidator.UUID.matcher(requestedLicenseId).matches()) {
            throw IssuingErrors.notFound(notFound);
        }
        String licenseId = PolicyValidator.normalizeId(requestedLicenseId);
        try {
            Optional<LicenseRecord> licenseRecord = this.licenseRecordStore.get(licenseId);
            if (licenseRecord.isEmpty() || !licenseRecord.get().hasLicense()) {
                throw IssuingErrors.notFound(notFound);
            }
            Optional<InstanceRecord> instance = this.configuration.getInstance(licenseRecord.get().getInstanceId());
            if (instance.isEmpty() || !account.equals(instance.get().getAccount())) {
                throw IssuingErrors.notFound(notFound);
            }
            return toLicenseKey(licenseRecord.get(), getKey(licenseRecord.get()));
        } catch (XWikiException e) {
            throw IssuingErrors.internal(String.format("Failed to read the license [%s].", licenseId), e);
        }
    }

    /**
     * @param licenseRecord a license record
     * @param key the license key, or {@code null}
     * @return the license in the API model
     */
    public static LicenseKey toLicenseKey(LicenseRecord licenseRecord, String key)
    {
        LicenseKey license = new LicenseKey();
        license.setLicenseId(licenseRecord.getLicenseId());
        license.setInstanceId(licenseRecord.getInstanceId());
        license.setFeatureId(licenseRecord.getFeatureId());
        license.setType(licenseRecord.getType() != null ? licenseRecord.getType().name() : null);
        license.setIssueDate(format(licenseRecord.getIssueDate()));
        license.setExpirationDate(format(licenseRecord.getExpirationDate()));
        license.setMaxUserCount(licenseRecord.getMaxUserCount());
        license.setKey(key);
        return license;
    }

    /**
     * @param instance an instance record
     * @param licenses the licenses of the instance, the latest issued first
     * @return the instance and its licenses in the API model; {@code keys} holds the key of the latest license of
     *     each feature
     */
    public static InstanceLicenses toInstanceLicenses(InstanceRecord instance, List<LicenseKey> licenses)
    {
        InstanceLicenses result = new InstanceLicenses();
        result.setInstanceId(instance.getInstanceId());
        result.setEnvironment(instance.getEnvironment() != null ? instance.getEnvironment().getValue() : null);
        result.setDomain(instance.getDomain());
        result.setProducts(instance.getProducts());
        result.setLicenses(licenses);

        Map<String, LicenseKey> latest = new LinkedHashMap<>();
        for (LicenseKey license : licenses) {
            if (license.getKey() != null) {
                latest.putIfAbsent(license.getFeatureId(), license);
            }
        }
        List<String> keys = new ArrayList<>();
        String expirationDate = null;
        for (LicenseKey license : latest.values()) {
            keys.add(license.getKey());
            if (license.getExpirationDate() != null && (expirationDate == null
                || Instant.parse(license.getExpirationDate()).isBefore(Instant.parse(expirationDate)))) {
                expirationDate = license.getExpirationDate();
            }
        }
        result.setKeys(String.join(",", keys));
        result.setExpirationDate(expirationDate);
        return result;
    }

    private static boolean isActive(LicenseRecord licenseRecord, Date now)
    {
        return licenseRecord.getExpirationDate() != null && licenseRecord.getExpirationDate().after(now);
    }

    /**
     * @param date a date, or {@code null}
     * @return the date in ISO-8601, in UTC, or {@code null}
     */
    public static String format(Date date)
    {
        return date != null ? date.toInstant().toString() : null;
    }

    private String getKey(LicenseRecord licenseRecord)
    {
        try {
            SignedLicense signedLicense = this.generatedLicenseStore.get(new LicenseId(licenseRecord.getLicenseId()));
            if (signedLicense != null) {
                return this.generatedLicenseStore.encode(signedLicense);
            }
            this.logger.warn("The signed license [{}] is missing from the store.", licenseRecord.getLicenseId());
        } catch (IOException e) {
            this.logger.warn("Failed to read the signed license [{}].", licenseRecord.getLicenseId(), e);
        }
        return null;
    }
}
