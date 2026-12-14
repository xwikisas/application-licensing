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

import java.util.List;

/**
 * One line of an instance import (spec 5.4), with the outcome of its checks.
 *
 * @version $Id$
 * @since 1.34
 */
public class ImportEntry
{
    /**
     * The outcome of an import line.
     */
    public enum Status
    {
        /**
         * The checks passed: the instance record is created (or would be, on a dry run).
         */
        IMPORT,

        /**
         * The instance is already imported for the account, so the line is ignored.
         */
        SKIP,

        /**
         * The line contradicts the license records and must be resolved by hand.
         */
        MISMATCH,

        /**
         * The records of the instance couldn't be read or written.
         */
        FAILED
    }

    /**
     * The line is malformed: wrong number of values, an instance id that isn't a UUID, or an unknown environment.
     */
    public static final String INVALID_ENTRY = "invalidEntry";

    /**
     * The instance id appears on an earlier line.
     */
    public static final String DUPLICATE = "duplicate";

    /**
     * The instance already has an instance record owned by the account.
     */
    public static final String ALREADY_IMPORTED = "alreadyImported";

    /**
     * The instance has no generated license on the store.
     */
    public static final String NO_LICENSE = "noLicense";

    private final int line;

    private final String instanceId;

    private final String environment;

    private final String domain;

    private Status status;

    private String reason;

    private String message;

    private List<String> products = List.of();

    /**
     * @param line the line number, starting at 1
     * @param instanceId the instance id
     * @param environment the environment, as written on the line
     * @param domain the domain, or {@code null}
     */
    public ImportEntry(int line, String instanceId, String environment, String domain)
    {
        this.line = line;
        this.instanceId = instanceId;
        this.environment = environment;
        this.domain = domain;
    }

    /**
     * Sets the outcome of the line.
     *
     * @param status the outcome
     * @param reason the reason code, or {@code null} for a line to import
     * @param message the explanation, or {@code null}
     */
    public void setStatus(Status status, String reason, String message)
    {
        this.status = status;
        this.reason = reason;
        this.message = message;
    }

    /**
     * @return the line number, starting at 1
     */
    public int getLine()
    {
        return this.line;
    }

    /**
     * @return the instance id
     */
    public String getInstanceId()
    {
        return this.instanceId;
    }

    /**
     * @return the environment, as written on the line
     */
    public String getEnvironment()
    {
        return this.environment;
    }

    /**
     * @return the domain, or {@code null}
     */
    public String getDomain()
    {
        return this.domain;
    }

    /**
     * @return the products recorded for the instance when it is imported, empty for a line that isn't imported
     */
    public List<String> getProducts()
    {
        return this.products;
    }

    /**
     * @param products the products recorded for the instance when it is imported
     */
    public void setProducts(List<String> products)
    {
        this.products = List.copyOf(products);
    }

    /**
     * @return the outcome, or {@code null} while the line isn't checked yet
     */
    public Status getStatus()
    {
        return this.status;
    }

    /**
     * @return the reason code (an {@link IssuingErrors} code or one of the constants of this class), or {@code null}
     *     for a line to import
     */
    public String getReason()
    {
        return this.reason;
    }

    /**
     * @return the explanation, or {@code null}
     */
    public String getMessage()
    {
        return this.message;
    }
}
