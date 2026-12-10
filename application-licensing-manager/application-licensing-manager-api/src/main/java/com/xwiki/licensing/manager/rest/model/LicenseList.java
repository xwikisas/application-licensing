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

/**
 * One page of the licenses of an account, per instance: the response of {@code GET /licenses}.
 *
 * @version $Id$
 * @since 1.34
 */
@Unstable
public class LicenseList extends IssueResponse
{
    private int total;

    private int start;

    private int number;

    /**
     * @return the number of instances that match the filters, on all the pages
     */
    public int getTotal()
    {
        return this.total;
    }

    /**
     * @param total the number of instances that match the filters, on all the pages
     */
    public void setTotal(int total)
    {
        this.total = total;
    }

    /**
     * @return the index of the first instance of this page, from 0
     */
    public int getStart()
    {
        return this.start;
    }

    /**
     * @param start the index of the first instance of this page, from 0
     */
    public void setStart(int start)
    {
        this.start = start;
    }

    /**
     * @return the maximum number of instances in a page
     */
    public int getNumber()
    {
        return this.number;
    }

    /**
     * @param number the maximum number of instances in a page
     */
    public void setNumber(int number)
    {
        this.number = number;
    }
}
