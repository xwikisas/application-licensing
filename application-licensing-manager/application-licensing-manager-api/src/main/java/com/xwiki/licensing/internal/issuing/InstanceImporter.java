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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.QueryException;

import com.xpn.xwiki.XWikiException;
import com.xwiki.licensing.LicenseType;
import com.xwiki.licensing.manager.IssuingException;

import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.FAILED;
import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.IMPORT;
import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.MISMATCH;
import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.SKIP;

/**
 * Imports the instances licensed by hand before the API (spec 5.4): creates an instance record for each line that
 * matches the license records, so that the account can renew the instance through the API. It never creates, changes
 * or re-signs a license. The lines that contradict the license records are reported instead of imported; once fixed,
 * they are imported by running the import again, which skips the instances already imported.
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = InstanceImporter.class)
@Singleton
public class InstanceImporter
{
    /**
     * The maximum number of lines of an import.
     */
    static final int MAX_ENTRIES = 1000;

    private static final Pattern SEPARATOR = Pattern.compile("[,;\t]");

    private static final int MAX_VALUES = 3;

    @Inject
    private Logger logger;

    @Inject
    private ApiConfiguration configuration;

    @Inject
    private LicenseRecordStore licenseRecordStore;

    @Inject
    private InstanceRecordStore instanceRecordStore;

    @Inject
    private VolumeLimits volumeLimits;

    /**
     * Checks, and unless it is a dry run imports, a list of instances for an account.
     *
     * @param account the account the instances are imported for; it must have a policy, enabled or not
     * @param productId the product the instances are licensed for, which must be allowed by the account's policy; or
     *     {@code null} or blank to record, for each instance, the products of the policy that its licenses cover
     * @param csv one {@code instanceId,environment[,domain]} per line; blank lines, lines starting with {@code #} and
     *     a header line are ignored, and {@code ;} or a tab may separate the values too
     * @param dryRun {@code true} to only check the lines, without writing anything
     * @return the outcome of each line, and the account's volume usage before and after the import
     * @throws IssuingException if the account has no policy (400 {@code noPolicy}), the product isn't allowed by the
     *     policy (400 {@code productNotAllowed}) or doesn't exist (400 {@code unknownProduct}), the list is empty or
     *     too long (400 {@code invalidRequest}), or the configuration can't be read (500)
     */
    public ImportResult importInstances(DocumentReference account, String productId, String csv, boolean dryRun)
        throws IssuingException
    {
        Policy policy = getPolicy(account);
        List<Product> products =
            StringUtils.isBlank(productId) ? getProducts(policy) : List.of(getProduct(policy, productId));
        List<ImportEntry> entries = parse(csv);
        if (!dryRun) {
            checkRecordAuthor();
        }

        Date now = new Date();
        VolumeUsage before = this.volumeLimits.getUsage(policy, now);
        VolumeUsage after = before.copy();
        long unlimited = VolumeLimits.getUnlimitedWeight(policy);
        Set<String> seen = new HashSet<>();
        for (ImportEntry entry : entries) {
            if (entry.getStatus() == null) {
                List<LicenseRecord> licenses = check(entry, account, products, seen);
                if (entry.getStatus() == IMPORT && !dryRun) {
                    importEntry(entry, account, now);
                }
                if (entry.getStatus() == IMPORT) {
                    count(after, entry, licenses, now, unlimited);
                }
            }
        }
        return new ImportResult(entries, dryRun, policy, before, after);
    }

    private Policy getPolicy(DocumentReference account) throws IssuingException
    {
        try {
            Optional<Policy> policy = this.configuration.getPolicy(account);
            if (policy.isEmpty()) {
                throw IssuingErrors.badRequest(IssuingErrors.NO_POLICY,
                    String.format("The account [%s] has no policy.", account));
            }
            return policy.get();
        } catch (XWikiException e) {
            throw IssuingErrors.internal(String.format("Failed to read the policy of [%s].", account), e);
        }
    }

    private Product getProduct(Policy policy, String productId) throws IssuingException
    {
        if (!policy.getProducts().contains(productId)) {
            throw IssuingErrors.badRequest(IssuingErrors.PRODUCT_NOT_ALLOWED,
                String.format("The policy of the account doesn't allow the product [%s].", productId));
        }
        return readProduct(productId).orElseThrow(() -> IssuingErrors.badRequest(IssuingErrors.UNKNOWN_PRODUCT,
            String.format("The product [%s] doesn't exist.", productId)));
    }

    /**
     * @return the existing products of the policy; the ones that don't exist are left out, as no license can be issued
     *     for them
     */
    private List<Product> getProducts(Policy policy) throws IssuingException
    {
        List<Product> products = new ArrayList<>();
        for (String productId : policy.getProducts()) {
            readProduct(productId).ifPresent(products::add);
        }
        return products;
    }

    private Optional<Product> readProduct(String productId) throws IssuingException
    {
        try {
            return this.configuration.getProduct(productId);
        } catch (XWikiException e) {
            throw IssuingErrors.internal(String.format("Failed to read the product [%s].", productId), e);
        }
    }

    private void checkRecordAuthor() throws IssuingException
    {
        try {
            if (this.configuration.getRecordAuthor() == null) {
                throw IssuingErrors.internal(
                    "License generation isn't configured: the page License.Code.LicenseConfig is missing.", null);
            }
        } catch (XWikiException e) {
            throw IssuingErrors.internal("Failed to read the license generation configuration.", e);
        }
    }

    /**
     * @param csv the import list
     * @return one entry per data line; the malformed lines already have their {@link ImportEntry.Status#MISMATCH}
     *     status
     */
    static List<ImportEntry> parse(String csv) throws IssuingException
    {
        List<ImportEntry> entries = new ArrayList<>();
        String[] lines = StringUtils.defaultString(csv).split("\r\n|\r|\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#") || entries.isEmpty() && isHeader(line)) {
                continue;
            }
            if (entries.size() == MAX_ENTRIES) {
                throw IssuingErrors.badRequest(IssuingErrors.INVALID_REQUEST,
                    String.format("The list has more than %d instances.", MAX_ENTRIES));
            }
            entries.add(parseLine(i + 1, line));
        }
        if (entries.isEmpty()) {
            throw IssuingErrors.badRequest(IssuingErrors.INVALID_REQUEST, "The list has no instance.");
        }
        return entries;
    }

    private static boolean isHeader(String line)
    {
        return StringUtils.startsWithIgnoreCase(line, "instanceId");
    }

    private static ImportEntry parseLine(int number, String line)
    {
        String[] values = SEPARATOR.split(line, -1);
        String instanceId = PolicyValidator.normalizeId(values[0].trim());
        String environment = values.length > 1 ? values[1].trim().toLowerCase(Locale.ROOT) : null;
        String domain = values.length > 2 ? StringUtils.trimToNull(values[2]) : null;
        ImportEntry entry = new ImportEntry(number, instanceId, environment, domain);

        String error = null;
        if (values.length > MAX_VALUES) {
            error = "The line has more than 3 values: instanceId, environment, domain.";
        } else if (!PolicyValidator.UUID.matcher(instanceId).matches()) {
            error = String.format("The instance id [%s] isn't a UUID.", instanceId);
        } else if (Environment.fromValue(environment).isEmpty()) {
            error = String.format("The environment [%s] isn't [prod] or [test].", environment);
        } else if (StringUtils.length(domain) > PolicyValidator.MAX_TEXT_LENGTH) {
            error = String.format("The domain is longer than %d characters.", PolicyValidator.MAX_TEXT_LENGTH);
        }
        if (error != null) {
            entry.setStatus(MISMATCH, ImportEntry.INVALID_ENTRY, error);
        }
        return entry;
    }

    /**
     * Checks a well-formed line against the instance and license records.
     *
     * @return the generated licenses of the instance
     */
    private List<LicenseRecord> check(ImportEntry entry, DocumentReference account, List<Product> products,
        Set<String> seen)
    {
        String instanceId = entry.getInstanceId();
        if (!seen.add(instanceId)) {
            entry.setStatus(MISMATCH, ImportEntry.DUPLICATE, "The instance is listed on an earlier line.");
            return List.of();
        }
        try {
            Optional<InstanceRecord> instance = this.configuration.getInstance(instanceId);
            if (instance.isPresent()) {
                if (account.equals(instance.get().getAccount())) {
                    entry.setStatus(SKIP, ImportEntry.ALREADY_IMPORTED, "The instance is already imported.");
                } else {
                    entry.setStatus(MISMATCH, IssuingErrors.INSTANCE_ID_TAKEN,
                        String.format("The instance belongs to [%s].", instance.get().getAccount()));
                }
                return List.of();
            }
            List<LicenseRecord> licenses = this.licenseRecordStore.getAllGenerated(instanceId);
            checkLicenses(entry, products, licenses);
            return licenses;
        } catch (XWikiException | QueryException e) {
            this.logger.warn("Failed to read the records of the instance [{}].", instanceId, e);
            entry.setStatus(FAILED, IssuingErrors.INTERNAL_ERROR, "The records of the instance can't be read.");
            return List.of();
        }
    }

    private static void checkLicenses(ImportEntry entry, List<Product> products, List<LicenseRecord> licenses)
    {
        List<String> covered = products.stream()
            .filter(product -> licenses.stream().anyMatch(license -> covers(license, product)))
            .map(Product::getId).collect(Collectors.toList());
        boolean paid = licenses.stream().anyMatch(license -> license.getType() == LicenseType.PAID);
        Environment environment = Environment.fromValue(entry.getEnvironment()).orElseThrow();
        if (licenses.isEmpty()) {
            entry.setStatus(MISMATCH, ImportEntry.NO_LICENSE, "The instance has no generated license.");
        } else if (environment == Environment.TEST && paid) {
            entry.setStatus(MISMATCH, IssuingErrors.ENVIRONMENT_CONFLICT,
                "The instance has a PAID license, so it can't be a test instance.");
        } else if (environment == Environment.PROD && !paid) {
            entry.setStatus(MISMATCH, IssuingErrors.ENVIRONMENT_CONFLICT,
                "The instance has only TRIAL or FREE licenses, so it can't be a production instance.");
        } else if (covered.isEmpty()) {
            entry.setStatus(MISMATCH, IssuingErrors.PRODUCT_CONFLICT,
                String.format("No license of the instance covers a feature of the products [%s].",
                    products.stream().map(Product::getId).collect(Collectors.joining(", "))));
        } else {
            entry.setProducts(covered);
            entry.setStatus(IMPORT, null, null);
        }
    }

    private static boolean covers(LicenseRecord license, Product product)
    {
        return product.getFeatureIds().stream().anyMatch(featureId -> featureId.equals(license.getFeatureId())
            || license.getDependentFeatureIds().contains(featureId));
    }

    private void importEntry(ImportEntry entry, DocumentReference account, Date now)
    {
        Environment environment = Environment.fromValue(entry.getEnvironment()).orElseThrow();
        try {
            this.instanceRecordStore.create(new InstanceRecord(entry.getInstanceId(), account, environment,
                entry.getDomain(), entry.getProducts(), InstanceRecord.Origin.IMPORT, now));
        } catch (XWikiException e) {
            this.logger.warn("Failed to import the instance [{}].", entry.getInstanceId(), e);
            entry.setStatus(FAILED, IssuingErrors.INTERNAL_ERROR, "The instance record can't be saved.");
        }
    }

    private static void count(VolumeUsage usage, ImportEntry entry, List<LicenseRecord> licenses, Date now,
        long unlimited)
    {
        if (licenses.stream().anyMatch(license -> VolumeLimits.isActive(license, now))) {
            Environment environment = Environment.fromValue(entry.getEnvironment()).orElseThrow();
            usage.add(entry.getInstanceId(), environment, VolumeLimits.getUserCount(licenses, now, unlimited));
        }
    }
}
