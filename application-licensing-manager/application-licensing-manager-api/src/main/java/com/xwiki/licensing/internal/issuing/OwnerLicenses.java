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

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.QueryException;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xwiki.licensing.manager.IssuingException;
import com.xwiki.licensing.manager.LicenseIssuingService;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.IssueRequest;
import com.xwiki.licensing.manager.rest.model.IssueResponse;
import com.xwiki.licensing.manager.rest.model.LicenseKey;
import com.xwiki.licensing.manager.rest.model.PolicyView;

/**
 * The License Issuing API for the account owner's store page ({@code License.API.WebHome}): the calls of
 * {@link LicenseIssuingService}, made as the current user, so that the page shows and changes only the data of the
 * account that is logged in (spec 4.6).
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = OwnerLicenses.class)
@Singleton
public class OwnerLicenses
{
    /**
     * Same rule as the REST API: an unknown field is refused, so that a misspelled field isn't silently ignored.
     */
    private static final ObjectMapper REQUEST_MAPPER =
        new ObjectMapper().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Inject
    private Logger logger;

    @Inject
    private Provider<XWikiContext> contextProvider;

    @Inject
    private LicenseIssuingService issuingService;

    @Inject
    private PolicyValidator validator;

    @Inject
    private LicenseViews views;

    @Inject
    private LicenseRecordStore licenseRecordStore;

    @Inject
    private ApiConfiguration configuration;

    /**
     * @return the current user, who is the account
     * @throws IssuingException 401 if the current user is a guest
     */
    public DocumentReference getAccount() throws IssuingException
    {
        DocumentReference account = this.contextProvider.get().getUserReference();
        if (account == null) {
            throw new IssuingException(401, IssuingErrors.UNAUTHENTICATED, "Authentication required.");
        }
        return account;
    }

    /**
     * @return the policy of the current user and its usage
     * @throws IssuingException if the current user has no enabled policy
     */
    public PolicyView getPolicy() throws IssuingException
    {
        return log(() -> this.issuingService.getPolicy(getAccount()));
    }

    /**
     * @param instanceId an instance id
     * @return the instance and all its licenses, with their keys
     * @throws IssuingException 404 if the instance doesn't belong to the current user, or if the current user has no
     *     enabled policy
     */
    public InstanceLicenses getInstance(String instanceId) throws IssuingException
    {
        return log(() -> {
            if (instanceId == null || !PolicyValidator.UUID.matcher(instanceId).matches()) {
                throw notFoundInstance(instanceId);
            }
            List<InstanceLicenses> instances = this.issuingService
                .list(getAccount(), PolicyValidator.normalizeId(instanceId), null, null, false, 0, 1).getInstances();
            if (instances == null || instances.isEmpty()) {
                throw notFoundInstance(instanceId);
            }
            return instances.get(0);
        });
    }

    /**
     * @param instanceId an instance id
     * @return the values the renewal form starts with, taken from the latest license of the instance
     * @throws IssuingException 404 if the instance doesn't belong to the current user, or if the current user has no
     *     enabled policy; 500 if the license records can't be read
     */
    public RenewalDefaults getRenewalDefaults(String instanceId) throws IssuingException
    {
        // Checks that the instance belongs to the current user.
        getInstance(instanceId);
        return log(() -> {
            Policy policy = this.validator.getPolicy(getAccount());
            try {
                Optional<InstanceRecord> instance =
                    this.configuration.getInstance(PolicyValidator.normalizeId(instanceId));
                List<LicenseRecord> records =
                    instance.isPresent() ? this.licenseRecordStore.getGenerated(instance.get()) : List.of();
                return RenewalDefaults.of(records.isEmpty() ? null : records.get(0), policy);
            } catch (XWikiException | QueryException e) {
                throw IssuingErrors.internal(
                    String.format("Failed to read the licenses of the instance [%s].", instanceId), e);
            }
        });
    }

    /**
     * @param licenseId a license id
     * @return the signed license file, the same as the one Sales downloads
     * @throws IssuingException 404 if the license doesn't belong to one of the current user's instances or if its file
     *     is missing, or if the current user has no enabled policy
     */
    public byte[] getLicenseFile(String licenseId) throws IssuingException
    {
        return log(() -> {
            LicenseKey license = this.issuingService.get(getAccount(), licenseId);
            if (license.getKey() == null) {
                throw IssuingErrors.notFound(String.format("The file of the license [%s] is missing.", licenseId));
            }
            return Base64.getMimeDecoder().decode(license.getKey());
        });
    }

    /**
     * Issues or renews licenses for the current user.
     *
     * @param fields the fields of the request, as in the REST API ({@code licensee} is a map); the blank values are
     *     left out
     * @return the issued licenses
     * @throws IssuingException if the request is invalid or the policy doesn't allow it
     */
    public IssueResponse issue(Map<String, ?> fields) throws IssuingException
    {
        return log(() -> {
            IssueRequest request;
            try {
                request = REQUEST_MAPPER.convertValue(withoutBlanks(fields), IssueRequest.class);
            } catch (IllegalArgumentException e) {
                throw IssuingErrors.badRequest(IssuingErrors.INVALID_REQUEST,
                    String.format("Invalid request: %s", e.getMessage()));
            }
            return this.issuingService.issue(getAccount(), request);
        });
    }

    /**
     * @return all the licenses of the current user's instances, without their keys (see
     *     {@link LicenseViews#list(DocumentReference, String, String, String, boolean, boolean)})
     * @throws IssuingException if the current user has no enabled policy
     */
    public List<InstanceLicenses> listWithoutKeys() throws IssuingException
    {
        return log(() -> {
            DocumentReference account = getAccount();
            this.validator.getPolicy(account);
            return this.views.list(account, null, null, null, false, false);
        });
    }

    private static IssuingException notFoundInstance(String instanceId)
    {
        return IssuingErrors.notFound(String.format("No instance [%s] among the instances of the account.",
            instanceId));
    }

    private static Map<String, Object> withoutBlanks(Map<?, ?> fields)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        if (fields != null) {
            for (Map.Entry<?, ?> field : fields.entrySet()) {
                Object value = field.getValue();
                if (value instanceof Map) {
                    Map<String, Object> nested = withoutBlanks((Map<?, ?>) value);
                    value = nested.isEmpty() ? null : nested;
                } else if (value != null && value.toString().isBlank()) {
                    value = null;
                }
                if (value instanceof String) {
                    value = ((String) value).trim();
                }
                if (value != null) {
                    result.put(String.valueOf(field.getKey()), value);
                }
            }
        }
        return result;
    }

    private <T> T log(OwnerCall<T> call) throws IssuingException
    {
        try {
            return call.call();
        } catch (IssuingException e) {
            if (e.getCause() != null) {
                this.logger.error("License Issuing API call of [{}] failed: {}",
                    this.contextProvider.get().getUserReference(), e.getMessage(), e.getCause());
            }
            throw e;
        }
    }

    @FunctionalInterface
    private interface OwnerCall<T>
    {
        T call() throws IssuingException;
    }
}
