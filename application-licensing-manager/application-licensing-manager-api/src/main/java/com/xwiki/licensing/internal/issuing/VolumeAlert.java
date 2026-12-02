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

/**
 * A volume limit threshold that an issuance crossed (spec 3.7, 5.3).
 *
 * @version $Id$
 * @since 1.34
 */
public final class VolumeAlert
{
    private final VolumeLimit limit;

    private final int threshold;

    private final long value;

    private final long max;

    /**
     * @param limit the volume limit
     * @param threshold the crossed threshold, in percent of the limit
     * @param value the usage after the issuance
     * @param max the limit
     */
    public VolumeAlert(VolumeLimit limit, int threshold, long value, long max)
    {
        this.limit = limit;
        this.threshold = threshold;
        this.value = value;
        this.max = max;
    }

    /**
     * @return the volume limit
     */
    public VolumeLimit getLimit()
    {
        return this.limit;
    }

    /**
     * @return the crossed threshold, in percent of the limit
     */
    public int getThreshold()
    {
        return this.threshold;
    }

    /**
     * @return the usage after the issuance
     */
    public long getValue()
    {
        return this.value;
    }

    /**
     * @return the limit
     */
    public long getMax()
    {
        return this.max;
    }

    @Override
    public String toString()
    {
        return String.format("%d%% of the limit of %d %s (now %d)", this.threshold, this.max, this.limit.getLabel(),
            this.value);
    }
}
