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
package com.xwiki.licensing.internal.issuing.model;

import javax.inject.Named;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.LocalDocumentReference;

import com.xpn.xwiki.objects.classes.BaseClass;

/**
 * Declares the class that marks the license records ({@code License.Data.<licenseId>}) created by the License Issuing
 * API. The API adds an object of this class next to the {@code License.Code.LicenseDetailsClass} object, so that the
 * records it issued can be told apart from the ones created by the store pages and Sales without changing
 * {@code LicenseDetailsClass} (a new property there would make the store update every existing record).
 *
 * @version $Id$
 * @since 1.34
 */
@Component
@Named(IssuedLicenseClassInitializer.CLASS_NAME)
@Singleton
public class IssuedLicenseClassInitializer extends AbstractApiClassInitializer
{
    /**
     * The serialized local reference of the class.
     */
    public static final String CLASS_NAME = "License.Code.API.IssuedLicenseClass";

    /**
     * The local reference of the class.
     */
    public static final LocalDocumentReference CLASS_REFERENCE =
        new LocalDocumentReference(CODE_SPACE, "IssuedLicenseClass");

    /**
     * The account that requested the license.
     */
    public static final String ACCOUNT = "account";

    /**
     * Default constructor.
     */
    public IssuedLicenseClassInitializer()
    {
        super(CLASS_REFERENCE);
    }

    @Override
    protected void createClass(BaseClass xclass)
    {
        xclass.addUsersField(ACCOUNT, "Account", false);
    }
}
