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
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.document.DocumentAuthors;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.LocalDocumentReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;
import org.xwiki.user.UserReference;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xwiki.licensing.LicenseType;
import com.xwiki.licensing.internal.issuing.model.IssuedLicenseClassInitializer;

/**
 * Reads and writes the license records ({@code License.Data.<licenseId>} pages). It writes them the way the
 * {@code License.Code.LicenseDetailsMacros} macros do, so that the store and Sales handle the records created by the
 * API like their own. The API only adds a {@code License.Code.API.IssuedLicenseClass} object to them, which tells them
 * apart from the others.
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = LicenseRecordStore.class)
@Singleton
public class LicenseRecordStore
{
    /**
     * The space holding the code and configuration of the License Manager.
     */
    public static final List<String> CODE_SPACE = List.of("License", "Code");

    /**
     * The space holding the license records.
     */
    public static final List<String> DATA_SPACE = List.of(CODE_SPACE.get(0), "Data");

    /**
     * The class of the license records.
     */
    public static final LocalDocumentReference DETAILS_CLASS =
        new LocalDocumentReference(CODE_SPACE, "LicenseDetailsClass");

    static final String LICENSE_ID = "licenseId";

    static final String TYPE = "type";

    static final String FIRST_NAME = "firstName";

    static final String LAST_NAME = "lastName";

    static final String EMAIL = "email";

    static final String INSTANCE_ID = "instanceId";

    static final String FEATURE_ID = "featureId";

    static final String DEPENDENT_FEATURE_IDS = "dependentFeatureIds";

    static final String EXTENSION_VERSION = "extensionVersion";

    static final String SUPPORT = "support";

    static final String MAX_USER_COUNT = "maxUserCount";

    static final String ISSUE_DATE = "issueDate";

    static final String EXPIRATION_DATE = "expirationDate";

    static final String HAS_LICENSE = "hasLicense";

    static final String SEND_EMAILS = "sendEmails";

    /**
     * See {@link #getOwnRecordFilters(String)}.
     */
    private static final String OWN_HISTORY = "(license.type <> 'trial' or license.issueDate <= %s)";

    private static final String API_TRIALS_JOIN =
        ", doc.object(" + IssuedLicenseClassInitializer.CLASS_NAME + ") issued";

    private static final String API_TRIALS = "license.type = 'trial' and license.issueDate > %s";

    private static final String FROM_RECORDS_ONLY = "from doc.object(License.Code.LicenseDetailsClass) license";

    private static final String FROM_RECORDS = FROM_RECORDS_ONLY + ' ';

    private static final String LATEST_FIRST =
        "order by license.issueDate desc, license.expirationDate desc, doc.creationDate desc";

    private static final String INSTANCE_QUERY = FROM_RECORDS + "where license.instanceId = :instanceId";

    private static final String WHERE_GENERATED = "where license.instanceId = :instanceId and license.hasLicense = 1 ";

    private static final String GENERATED = FROM_RECORDS + WHERE_GENERATED;

    private static final String GENERATED_QUERY = GENERATED + LATEST_FIRST;

    /**
     * Same filter and order as the {@code #getLicenseQuery} macro, restricted to the records that have a signed
     * license (the macro also matches the requests that Sales hasn't generated yet).
     */
    private static final String FEATURE = "and (license.featureId = :featureId "
        + "or :featureId member of license.dependentFeatureIds) ";

    private static final String CREATED_DATE_PARAMETER = ":createdDate";

    private static final String INSTANCE_ID_PARAMETER = INSTANCE_ID;

    /**
     * Orders the records as {@link #LATEST_FIRST} does, once the results of two queries are merged.
     */
    private static final Comparator<LicenseRecord> LATEST_RECORD_FIRST =
        Comparator.comparing(LicenseRecord::getIssueDate, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(LicenseRecord::getExpirationDate, Comparator.nullsFirst(Comparator.naturalOrder()))
            .reversed();

    @Inject
    private Provider<XWikiContext> contextProvider;

    @Inject
    private QueryManager queryManager;

    @Inject
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @Inject
    @Named("compactwiki")
    private EntityReferenceSerializer<String> compactSerializer;

    @Inject
    private ApiConfiguration configuration;

    /**
     * Restricts the license records of an instance to its own ones. Each filter is run in a separate query: the
     * results of the filters don't overlap.
     *
     * @version $Id$
     */
    public static final class OwnRecordFilter
    {
        private final String join;

        private final String condition;

        OwnRecordFilter(String join, String condition)
        {
            this.join = join;
            this.condition = condition;
        }

        /**
         * @return what to add to the {@code from} clause right after the {@code license} object (empty, or starting
         *     with a comma)
         */
        public String getJoin()
        {
            return this.join;
        }

        /**
         * @return the condition to add to the {@code where} clause
         */
        public String getCondition()
        {
            return this.condition;
        }
    }

    /**
     * Creates the record of a license. The record page must not exist yet.
     *
     * @param licenseRecord the record to save; its license id names the page
     * @throws XWikiException if the page already exists or can't be saved
     */
    public void create(LicenseRecord licenseRecord) throws XWikiException
    {
        XWikiContext xcontext = this.contextProvider.get();
        XWikiDocument document = xcontext.getWiki().getDocument(getReference(licenseRecord.getLicenseId()), xcontext);
        // Same check as #addLicenseDetails: never overwrite an existing record.
        if (!document.isNew()) {
            throw new XWikiException(XWikiException.MODULE_XWIKI_STORE, XWikiException.ERROR_XWIKI_UNKNOWN,
                String.format("The license record [%s] already exists.", document.getDocumentReference()));
        }
        document = document.clone();

        BaseObject object = document.newXObject(DETAILS_CLASS, xcontext);
        object.set(LICENSE_ID, licenseRecord.getLicenseId(), xcontext);
        object.set(TYPE, licenseRecord.getType().name().toLowerCase(Locale.ROOT), xcontext);
        object.set(FIRST_NAME, StringUtils.defaultString(licenseRecord.getFirstName()), xcontext);
        object.set(LAST_NAME, StringUtils.defaultString(licenseRecord.getLastName()), xcontext);
        object.set(EMAIL, StringUtils.defaultString(licenseRecord.getEmail()), xcontext);
        object.set(INSTANCE_ID, licenseRecord.getInstanceId(), xcontext);
        object.set(FEATURE_ID, licenseRecord.getFeatureId(), xcontext);
        object.set(DEPENDENT_FEATURE_IDS, new ArrayList<>(licenseRecord.getDependentFeatureIds()), xcontext);
        object.set(EXTENSION_VERSION, StringUtils.defaultString(licenseRecord.getExtensionVersion()), xcontext);
        object.set(SUPPORT, StringUtils.defaultString(licenseRecord.getSupport()), xcontext);
        if (licenseRecord.getMaxUserCount() != null) {
            object.set(MAX_USER_COUNT, licenseRecord.getMaxUserCount(), xcontext);
        }
        object.set(ISSUE_DATE, licenseRecord.getIssueDate(), xcontext);
        object.set(EXPIRATION_DATE, licenseRecord.getExpirationDate(), xcontext);
        object.set(HAS_LICENSE, toInt(licenseRecord.hasLicense()), xcontext);
        object.set(SEND_EMAILS, toInt(licenseRecord.isSendEmails()), xcontext);
        markIssuedByApi(document, licenseRecord, xcontext);

        UserReference author = this.configuration.getRecordAuthor();
        DocumentAuthors authors = document.getAuthors();
        authors.setCreator(author);
        authors.setEffectiveMetadataAuthor(author);
        authors.setOriginalMetadataAuthor(author);
        authors.setContentAuthor(author);
        // Same comment as #generateLicense, since the API creates the record and the license at once.
        xcontext.getWiki().saveDocument(document, "License generated", true, xcontext);
    }

    private void markIssuedByApi(XWikiDocument document, LicenseRecord licenseRecord, XWikiContext xcontext)
        throws XWikiException
    {
        if (licenseRecord.getIssuingAccount() != null) {
            BaseObject issued = document.newXObject(IssuedLicenseClassInitializer.CLASS_REFERENCE, xcontext);
            issued.set(IssuedLicenseClassInitializer.ACCOUNT, this.compactSerializer.serialize(
                licenseRecord.getIssuingAccount(), this.configuration.getMainWiki()), xcontext);
        }
    }

    /**
     * @param licenseId a license id
     * @return the record of the license, or empty if there is none
     * @throws XWikiException if the record page can't be read
     */
    public Optional<LicenseRecord> get(String licenseId) throws XWikiException
    {
        return read(getReference(licenseId));
    }

    /**
     * Deletes the record of a license, without sending it to the recycle bin. Used to undo a failed issuance.
     *
     * @param licenseId a license id
     * @throws XWikiException if the record page can't be deleted
     */
    public void delete(String licenseId) throws XWikiException
    {
        XWikiContext xcontext = this.contextProvider.get();
        XWikiDocument document = xcontext.getWiki().getDocument(getReference(licenseId), xcontext);
        if (!document.isNew()) {
            xcontext.getWiki().deleteDocument(document, false, xcontext);
        }
    }

    /**
     * The records of an API instance that count as its licenses are:
     * <ul>
     * <li>the paid and free licenses, which only Sales and the paid orders issue besides the API;</li>
     * <li>the licenses issued before the instance record was created (the history of an imported instance);</li>
     * <li>the trial licenses that the API issued.</li>
     * </ul>
     * The trial licenses issued later by anything else than the API are left out: the store issues trials to anyone
     * who knows an instance id, so they must not decide the licensee, the expiration, the keys or the usage of an
     * account's instance. The API marks its records with a {@code License.Code.API.IssuedLicenseClass} object, and
     * XWQL can only require an object through a join, which would leave out the records without it, so it's two
     * queries whose results don't overlap.
     *
     * @param createdDate the creation date of the instance record in the query: a parameter or a property of the
     *     instance object
     * @return the two filters on the {@code license} object (the object of the record page {@code doc}), to run in
     *     separate queries
     */
    public static List<OwnRecordFilter> getOwnRecordFilters(String createdDate)
    {
        return List.of(new OwnRecordFilter("", String.format(OWN_HISTORY, createdDate)),
            new OwnRecordFilter(API_TRIALS_JOIN, String.format(API_TRIALS, createdDate)));
    }

    /**
     * Finds the license currently in use for a feature on an API instance, choosing among its generated licenses (see
     * {@link #getOwnRecordFilters(String)}) the way the {@code #getLicenseQuery} macro does: latest issue date
     * first, then latest expiration date.
     *
     * @param instance an instance record
     * @param featureId a feature, matched against the licensed feature and its dependent features
     * @return the record of the latest license, or empty if the feature was never licensed on the instance
     * @throws XWikiException if the records can't be read
     * @throws QueryException if the query fails
     */
    public Optional<LicenseRecord> getLatest(InstanceRecord instance, String featureId)
        throws XWikiException, QueryException
    {
        return getOwnRecords(instance, FEATURE, featureId, 1).stream().findFirst();
    }

    /**
     * @param instance an instance record
     * @return the records of the generated licenses of the API instance (see {@link #getOwnRecordFilters(String)}),
     *     the latest issued first
     * @throws XWikiException if the records can't be read
     * @throws QueryException if the query fails
     */
    public List<LicenseRecord> getGenerated(InstanceRecord instance) throws XWikiException, QueryException
    {
        return getOwnRecords(instance, "", null, -1);
    }

    private List<LicenseRecord> getOwnRecords(InstanceRecord instance, String filter, String featureId, int limit)
        throws XWikiException, QueryException
    {
        // An instance record always has a creation date; without it, no license counts as history.
        Date createdDate = instance.getCreatedDate() != null ? instance.getCreatedDate() : new Date(0);
        List<LicenseRecord> records = new ArrayList<>();
        for (OwnRecordFilter own : getOwnRecordFilters(CREATED_DATE_PARAMETER)) {
            Query query = createQuery(FROM_RECORDS_ONLY + own.getJoin() + ' ' + WHERE_GENERATED + filter + "and "
                + own.getCondition() + ' ' + LATEST_FIRST)
                .bindValue(INSTANCE_ID_PARAMETER, instance.getInstanceId())
                .bindValue(CREATED_DATE_PARAMETER.substring(1), createdDate);
            if (featureId != null) {
                query.bindValue(FEATURE_ID, featureId);
            }
            if (limit > 0) {
                query.setLimit(limit);
            }
            for (Object fullName : query.execute()) {
                read(resolve((String) fullName)).ifPresent(records::add);
            }
        }
        records.sort(LATEST_RECORD_FIRST);
        return limit > 0 && records.size() > limit ? records.subList(0, limit) : records;
    }

    /**
     * @param instanceId an instance id
     * @return whether the store holds any license record (generated or not) for the instance
     * @throws QueryException if the query fails
     */
    public boolean hasRecords(String instanceId) throws QueryException
    {
        return !createQuery(INSTANCE_QUERY).bindValue(INSTANCE_ID_PARAMETER, instanceId).setLimit(1).execute()
            .isEmpty();
    }

    /**
     * @param instanceId an instance id
     * @return the records of all the generated licenses of the instance, whatever issued them, the latest issued
     *     first; used before the instance has a record (import), see {@link #getGenerated(InstanceRecord)} otherwise
     * @throws XWikiException if the records can't be read
     * @throws QueryException if the query fails
     */
    public List<LicenseRecord> getAllGenerated(String instanceId) throws XWikiException, QueryException
    {
        List<LicenseRecord> records = new ArrayList<>();
        for (Object fullName : createQuery(GENERATED_QUERY).bindValue(INSTANCE_ID_PARAMETER, instanceId).execute()) {
            read(resolve((String) fullName)).ifPresent(records::add);
        }
        return records;
    }

    private Query createQuery(String statement) throws QueryException
    {
        return this.queryManager.createQuery(statement, Query.XWQL).setWiki(this.configuration.getMainWiki().getName());
    }

    private DocumentReference getReference(String licenseId)
    {
        return new DocumentReference(this.configuration.getMainWiki().getName(), DATA_SPACE, licenseId);
    }

    private DocumentReference resolve(String fullName)
    {
        return this.documentReferenceResolver.resolve(fullName, this.configuration.getMainWiki());
    }

    @SuppressWarnings("unchecked")
    private Optional<LicenseRecord> read(DocumentReference reference) throws XWikiException
    {
        XWikiContext xcontext = this.contextProvider.get();
        XWikiDocument document = xcontext.getWiki().getDocument(reference, xcontext);
        BaseObject object = document.getXObject(DETAILS_CLASS);
        if (object == null) {
            return Optional.empty();
        }

        LicenseRecord licenseRecord = new LicenseRecord();
        licenseRecord.setLicenseId(object.getStringValue(LICENSE_ID));
        licenseRecord.setType(toLicenseType(object.getStringValue(TYPE)));
        licenseRecord.setFirstName(object.getStringValue(FIRST_NAME));
        licenseRecord.setLastName(object.getStringValue(LAST_NAME));
        licenseRecord.setEmail(object.getStringValue(EMAIL));
        licenseRecord.setInstanceId(object.getStringValue(INSTANCE_ID));
        licenseRecord.setFeatureId(object.getStringValue(FEATURE_ID));
        licenseRecord.setDependentFeatureIds(object.getListValue(DEPENDENT_FEATURE_IDS));
        licenseRecord.setExtensionVersion(object.getStringValue(EXTENSION_VERSION));
        licenseRecord.setSupport(object.getStringValue(SUPPORT));
        if (object.safeget(MAX_USER_COUNT) != null) {
            licenseRecord.setMaxUserCount(object.getLongValue(MAX_USER_COUNT));
        }
        licenseRecord.setIssueDate(object.getDateValue(ISSUE_DATE));
        licenseRecord.setExpirationDate(object.getDateValue(EXPIRATION_DATE));
        licenseRecord.setHasLicense(object.getIntValue(HAS_LICENSE) == 1);
        licenseRecord.setSendEmails(object.getIntValue(SEND_EMAILS) == 1);
        BaseObject issued = document.getXObject(IssuedLicenseClassInitializer.CLASS_REFERENCE);
        if (issued != null) {
            String account = StringUtils.trimToNull(issued.getStringValue(IssuedLicenseClassInitializer.ACCOUNT));
            licenseRecord.setIssuingAccount(account != null ? resolve(account) : null);
        }
        return Optional.of(licenseRecord);
    }

    private static LicenseType toLicenseType(String value)
    {
        return StringUtils.isBlank(value) ? null : EnumUtils.getEnumIgnoreCase(LicenseType.class, value.trim());
    }

    private static Integer toInt(boolean value)
    {
        return value ? 1 : 0;
    }
}
