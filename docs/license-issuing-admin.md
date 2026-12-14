# License Issuing API: administration guide

This guide is for the XWiki SAS store administrators and Sales. It explains how to give an account access to the
[License Issuing API](license-issuing-api.md), how to bring existing instances under the API, and how to follow its
usage. Everything happens on the store, in the admin-only `License` space.

Available since Licensing Application 1.34 (`application-licensing-manager-ui`, installed on the store only).

## How it fits together

| Data | Page | Holds |
|---|---|---|
| Product | `License.Code.API.Products.<productId>` | The extensions licensed together |
| Policy | `License.Code.API.Policies.<userName>` | What one account may issue, and its limits |
| Instance record | `License.API.Instances.<instanceId>` | The account, environment, domain and products of an instance used through the API |
| License record | `License.Data.<licenseId>` | One license, as for the licenses Sales issues (`LicenseDetailsClass`) |

The API creates the license records and the signed licenses exactly like the *Generate License* button: same signing
keys, same `generated-licenses` file store. The instance records are what ties a license to
an account; they are used for the policy checks, the usage counts and the report.

The classes (`License.Code.API.ProductClass`, `PolicyClass`, `InstanceClass`, `IssuedLicenseClass`) are created
automatically when the extension starts.

## 1. Check the license generation setup

The API signs licenses with the configuration Sales already uses: the `license-keystore`, the certificates in
`License.Certificates` and the key passwords on `License.Code.LicenseConfig`. If *Generate License* works, the API
works.

On `License.Code.LicenseConfig`, the **API record author** (`apiRecordAuthor`) is the user written as the author of
the records the API creates. Pick a technical user. When it's empty, the last author of `License.Code.LicenseConfig` is
used. The calling account doesn't need any right on the `License` space: it is recorded on the instance record.

### Access tokens

So that accounts can call the API with an access token instead of their password, install the
[Token Authenticator](https://extensions.xwiki.org/xwiki/bin/view/Extension/OpenID%20Connect/Token%20Authenticator/)
(`org.xwiki.contrib.oidc:token-authenticator`) on the main wiki. It becomes the store's authenticator and hands every
request without a token to the previous one, so browser logins and basic authentication keep working.

If the store already has the OpenID Connect authenticator, keep all the `org.xwiki.contrib.oidc` modules on the same
version: upgrade `oidc-authenticator` first, then install the Token Authenticator at that version. Installing a newer
Token Authenticator alone also upgrades the modules it shares with the authenticator (`oidc-api`, `oidc-consent`, the
Nimbus libraries) and leaves the older authenticator on top of them. On XWiki 17.10.14+, 18.4.5+ and 18.8.0+, use
version 2.30.1 or later: older versions may fail to validate the tokens
([OIDC-334](https://jira.xwiki.org/browse/OIDC-334)). Upgrading the authenticator changes the login of the running
wiki: do it in a maintenance window and check the login right after.

Then, in `xwiki.cfg`:

```
xwiki.authentication.authclass=org.xwiki.contrib.oidc.token.TokenAuthService
```

and in `xwiki.properties`, with the previous value of `xwiki.authentication.authclass` (leave it out if there was none):

```
oidc.token.authenticator=org.xwiki.contrib.oidc.auth.OIDCAuthServiceImpl
oidc.consent.createConsentEnabled=true
```

Then restart, and check that the browser login still works.

## 2. Create the products

Create a page `License.Code.API.Products.<productId>`; the page name is the product id that accounts send (for example
`pro-apps`). Add a `License.Code.API.ProductClass` object:

| Field | Description |
|---|---|
| Feature ids | The extension ids licensed by the product, one license each (for example `com.xwiki.pro:xwiki-pro-ui`). |
| Extension versions | Optional, one `featureId=version` per line: the version whose licensed dependencies are covered. By default the latest stable version is used. |
| Feature ids renewed | The feature ids a renewal issues again. Leave out an extension that shouldn't be renewed through the API. Empty means all of them. |

## 3. Give an account access

1. The account is a regular store user, one per partner or customer (for example one account per distributor).
2. Create a page `License.Code.API.Policies.<userName>` (the user's page name) with a `License.Code.API.PolicyClass`
   object. Its **Account** field must be that same user, otherwise the policy is ignored.

| Field | Default | Description |
|---|---|---|
| Account | | The user the policy applies to. |
| Enabled | yes | A disabled policy refuses every request (`403 policyDisabled`); the account still sees a warning on its page. Use it to suspend an account. |
| Products | | The product ids the account may use. |
| Allowed environments | | `prod` (paid licenses) and/or `test` (trial licenses). |
| Production / Test license durations | `1y` / `6m` | The durations the account may request, as `<number><unit>` (`d`, `w`, `m`, `y`). The first one is the default. |
| Production expiration limit | none | Production licenses can't end after this date. Set it to the end of the contract when you create the policy, and move it when the contract is renewed: a renewal adds its duration to the current expiration, so without a limit an account can renew several times in a row and get licenses that run years past its contract. |
| Maximum / Default user count per instance | none | The maximum, and the value used when the request has none. `-1` means unlimited. |
| May choose instance ids | no | Whether the account may send its own instance ids for new instances. |
| May promote test instances to production | no | Whether a production request for one of the account's test instances promotes it: the instance gets paid licenses counted from the request, with the policy defaults, and becomes a production instance for good. |
| Maximum batch size | 10 | The number of new instances one request may create. |
| Licensee modes / Default licensee mode | partner | Who the licenses are issued to: `partner` (the licensee fields below), `customer` (details sent in the request) or `none`. |
| Licensee first name, last name, email | | The licensee in `partner` mode. |
| Support levels / Default support level | none | The support levels the account may request, and the default. |
| Maximum licenses issued per day | 25 | Rate limit over a rolling 24 hours, counting the licenses of the account's instances (see the notes below for the trials left out). Over it, requests get `429` and the alert recipients get an email. |
| Maximum active production / test instances, Maximum total users | none | Volume limits. An instance is active while one of its licenses hasn't expired. The total users sum the user limits of the active production instances. |
| Quota mode | alert | `alert`: email the alert recipients at 80% and 100% of a volume limit. `reject`: also refuse what would go over it (`403 quotaExceeded`). |
| Send expiration reminders | no | Whether the licensee gets the store's expiration reminder emails for these licenses (the `sendEmails` flag of the license records). |
| Alert recipients | `XWikiAdminGroup` | The groups emailed when a limit is reached. Their members need an email address, and the store needs a mail server. |

The fields *Quota period*, *Contract renewal date* and *Sales notification* are stored but not used yet.

3. Give the account an access token: in its profile, section *Applications*, enter an application name (for example
   the pipeline that will use it), choose an expiration and click *Create*. The token is shown only once: send it to the
   account owner over a secure channel. The account can also create its own tokens there when it logs in. Creating one
   for another user needs programming rights on that user's profile. Deleting the token there revokes it.

The account can then:

* call the REST API with its token, or with its store user name and password;
* open the page *License Issuing API* (`License.API.WebHome`): every logged-in user can open it, but it shows only the
  current user's policy and licenses. Users without a policy see a short message.

## 4. Import the instances licensed before the API

Instances that Sales licensed by hand can't be renewed through the API until they are imported: otherwise any account
allowed to choose instance ids could take them over. The API refuses them with `409 instanceNotImported`.

Open `License.API.Import` (administrators only):

1. Choose the account (only accounts with a policy are listed). The product is optional:
   * Leave it empty (*From the licenses of each instance*) to record, for each instance, the products of the account's
     policy that its licenses cover. This is the usual choice: the licenses already say which apps the instance has.
   * Choose a product to import only instances that have a license for one of its extensions, and record that product.
2. Paste the instances, or load a CSV file, one `instanceId,environment,domain` line each, for example
   `1b2b3c4d-...,prod,wiki.example.org`. The domain is optional.
3. Click **Dry run**. Nothing is written; each line gets a status:
   * **To import**: the instance will be added to the account, with the products shown on its line.
   * **Skipped**: already imported for this account.
   * **Mismatch**: an invalid line, listed twice, owned by another account, no generated license for it, the
     environment contradicts its licenses (a paid license means `prod`), or its licenses cover none of the products.
   * **Failed**: a store error; see the server logs.

   The usage table shows the account's usage before and after the import, against its limits.
4. Click **Import**. Only the lines that were *To import* are written. Running it again skips what is already imported.

Imported instances are counted in the usage like the others, and the account can renew them right away.

## 5. Follow the usage

* `License.API.Instances.WebHome` lists the instance records: account, environment, domain, product, origin (API or
  import) and creation date. To see the licenses of an instance, filter the license list (`License.Data.WebHome`) by its
  instance id.
* `License.API.Report` (administrators only) shows, for a period (the current month by default), each account's policy
  status, its usage against its limits, its instances and the licenses it issued. **Export CSV** downloads one line
  per instance (account, environment, domain, product, origin, whether it's active and until when, users, licenses
  issued in the period), for billing.

## Notes

* Customer wikis are not involved: the licenses are checked offline, and nothing changes in the licensor.
* A test instance gets trial licenses. It can become a production instance only when its policy allows promotions; the
  paid licenses then replace the trials on the wiki, because they are newer. A production instance never goes back to
  `test`, because a newer trial license would replace the paid one on the wiki.
* An instance can hold several products. An account adds one by requesting it for the instance; the import adds the
  product it is run for to a new instance record only. The instance list, the report and its CSV export show all the
  products of an instance (separated by spaces in the CSV).
* Licenses issued through the API appear in `License.Data` like the others, so the existing Sales tools (download,
  *Copy and Extend*) work on them too. `License.Code.LicenseDetailsClass` is unchanged: the API marks its records with an
  extra `License.Code.API.IssuedLicenseClass` object holding the account that requested the license.
* For an account's instance, the API only takes into account its own licenses: the ones it issued, the paid and free
  licenses, and the licenses issued before the instance was imported. The trial licenses that the store issues to any
  wiki that asks for the instance id are left out of renewals, keys, usage and limits.
* The `licensing.manager.issuing` script service only answers scripts written by a user with programming rights, as the
  `License.API.*` pages are. Keep those pages saved by such a user.
