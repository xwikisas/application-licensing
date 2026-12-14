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
package com.xwiki.licensing.manager.rest.model;

import org.xwiki.stability.Unstable;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The body of an error response.
 *
 * @version $Id$
 * @since 1.34
 */
@Unstable
public class ErrorBody
{
    private String code;

    private String message;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long retryAfter;

    /**
     * @return the error code (e.g. {@code productNotAllowed})
     */
    public String getCode()
    {
        return this.code;
    }

    /**
     * @param code the error code (e.g. {@code productNotAllowed})
     */
    public void setCode(String code)
    {
        this.code = code;
    }

    /**
     * @return the error message
     */
    public String getMessage()
    {
        return this.message;
    }

    /**
     * @param message the error message
     */
    public void setMessage(String message)
    {
        this.message = message;
    }

    /**
     * @return the number of seconds after which the request fits again, on a {@code 429 rateLimited} error only (the
     *     {@code Retry-After} header gives the same time as an HTTP date); {@code null} on the other errors
     */
    public Long getRetryAfter()
    {
        return this.retryAfter;
    }

    /**
     * @param retryAfter the number of seconds after which the request fits again, or {@code null}
     */
    public void setRetryAfter(Long retryAfter)
    {
        this.retryAfter = retryAfter;
    }
}
