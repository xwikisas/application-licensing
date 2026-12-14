# License Issuing API

The License Issuing API lets an authorized account on the store (store.xwiki.com) issue, renew and list licenses for
the XWiki SAS paid extensions, without going through Sales. It is meant for deployment pipelines that install XWiki
automatically: the pipeline asks for the licenses of a new deployment, passes the keys to the wiki, and renews them
before they expire.

The licenses are the same as the ones Sales issues: same records on the store, same signing keys, same format. Nothing
changes on the customer wikis.

Available since Licensing Application 1.34 (store side). The API is marked unstable: it may still change in a later
version.

## Overview

* Base URL: `https://store.xwiki.com/xwiki/rest/licensing`
* Authentication: the store account, with an **access token** (recommended) or HTTP basic authentication; see
  [Authentication](#authentication). Each account has a **policy**, set up by XWiki SAS, that says what it may issue: products, environments,
  durations, user counts, support levels, licensee and limits. A request outside the policy is refused.
* Format: JSON in and out. `POST` requests must have `Content-Type: application/json`.
* Instances: a license is bound to an **instance id**, a UUID that identifies one XWiki deployment (all the nodes of a
  cluster share it). By default the store generates the instance id. An account may send its own ids only when its
  policy allows it.
* Environments: `prod` instances get **paid** licenses, `test` instances get **trial** licenses. A test instance can be
  promoted to production when the policy allows it (see below); a production instance never goes back to test.
* Products: a product is a set of extensions licensed together (for example a bundle of apps). One request issues one
  license per extension of the product. An instance can hold several products: a request for another product on an
  instance the account owns adds it.

| Method | Path | Does |
|---|---|---|
| `POST` | `/licenses` | Issue licenses for new instances, or renew an instance |
| `GET` | `/licenses` | List the licenses of the account's instances |
| `GET` | `/licenses/{licenseId}` | Get one license |
| `GET` | `/policy` | Get the account's policy and current usage |

## Authentication

Every request is made as the store account. There are two ways to authenticate it:

* **Access token (recommended).** Send `Authorization: Bearer <token>`. The token is created in the account's profile on
  the store (*Profile* > *Applications*, the store's
  [Token Authenticator](https://extensions.xwiki.org/xwiki/bin/view/Extension/OpenID%20Connect/Token%20Authenticator/)),
  by the account itself or by XWiki SAS. It is shown only once, can expire (7, 30, 60, 90 days, a custom date or never)
  and can be deleted at any time without changing the account's password. Use one token per pipeline, and give it an
  application name that says where it is used.
* **HTTP basic authentication**, with the account's user name and password (`curl -u "$ACCOUNT:$PASSWORD"`).

A token acts as the account: it has the same rights on the store, no more. Keep it as secret as a password, and create a
new one before it expires: an expired or deleted token gets `401 unauthenticated`, like a wrong password. The token goes
in the `Authorization` header with the `Bearer ` prefix; without the prefix it is ignored.

The examples below use a token in `$TOKEN`.

## Issue licenses: `POST /licenses`

### New instances

```http
POST /xwiki/rest/licensing/licenses
Content-Type: application/json

{
  "product": "pro-apps",
  "environment": "prod",
  "domain": "wiki.example.org",
  "maxUserCount": 500,
  "duration": "1y"
}
```

```bash
curl -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"product": "pro-apps", "environment": "prod", "domain": "wiki.example.org"}' \
  https://store.xwiki.com/xwiki/rest/licensing/licenses
```

| Field | Required | Description |
|---|---|---|
| `product` | yes | A product the policy allows. For an instance the account owns, another product adds it to the instance. |
| `environment` | yes | `prod` or `test`, if the policy allows it. For a test instance the account owns, `prod` promotes it, if the policy allows promotions. |
| `count` | no | The number of new instances, 1 by default, at most the policy's batch size. Not with `instanceId`. |
| `instanceId` | no | A UUID, in any case (instance ids are stored in lower case, as XWiki writes them). For a new instance, only if the policy allows choosing instance ids. For an instance the account already owns, the request is a renewal (below). |
| `domain` | no | The domain of the deployment. It is recorded for tracking only; the license doesn't depend on it. |
| `maxUserCount` | no | The number of users, `-1` for unlimited. Defaults to the policy's default, else its maximum. A renewal keeps the current one (below). |
| `duration` | no | One of the durations the policy allows for the environment, as `<number><unit>` with the unit `d`, `w`, `m` or `y` (`1y`, `6m`). Defaults to the first allowed duration. |
| `support` | no | A support level the policy allows. Defaults to the policy's default. A renewal keeps the current one (below). |
| `licenseeMode` | no | Who the licenses are issued to: `partner` (the details on the policy), `customer` (the `licensee` sent) or `none`. Defaults to the policy's default; the policy lists the allowed modes. A renewal keeps the current licensee (below). |
| `licensee` | with `customer` | `{"firstName": "...", "lastName": "...", "email": "..."}`. Only with the `customer` mode. |

Unknown fields are refused, so that a typo doesn't go unnoticed.

The response is `201 Created`, with one entry per instance:

```json
{
  "instances": [
    {
      "instanceId": "1b2b3c4d-...",
      "environment": "prod",
      "domain": "wiki.example.org",
      "products": ["pro-apps"],
      "expirationDate": "2027-12-03T10:15:30Z",
      "licenses": [
        {
          "licenseId": "8f0e...",
          "instanceId": "1b2b3c4d-...",
          "featureId": "com.xwiki.pro:xwiki-pro-ui",
          "type": "PAID",
          "issueDate": "2026-12-03T10:15:30Z",
          "expirationDate": "2027-12-03T10:15:30Z",
          "maxUserCount": 500,
          "key": "MIIZ..."
        }
      ],
      "keys": "MIIZ...,MIIa..."
    }
  ]
}
```

* `key` is the license, Base64 encoded on one line. It is what an administrator pastes in the Licenses administration
  of the wiki, or what the deployment passes to the wiki.
* `keys` joins the current keys of the instance with commas, one per extension of the product, ready to be passed to
  the deployment in one value.
* Dates are ISO-8601, in UTC.

The request is all or nothing: when one license of a batch can't be issued, none is.

### Sending the same request again

A request identical to one the account sent in the last 5 minutes issues nothing new. The response is the one of the
first request, with the same `201` status, the same instances and keys, and `"replayed": true`. A pipeline can therefore
retry a request after a timeout or a network error without getting a second instance or a second renewal, which would
count against its limits.

* Identical means every field is equal. A request that changes one field, even only the domain, is a new request.
* Only requests that issued licenses are remembered. The retry of a refused request is checked again.
* A later request that issues licenses for the same instance (a renewal, a promotion, another product) ends the
  replay: the first request, sent again, is checked again as a new request.
* The policy is checked again: a disabled account gets `403 policyDisabled`, not the earlier licenses.
* For several new instances, send one request with `count`, or requests that differ (for example by `domain`): the same
  request for a new instance sent twice within 5 minutes returns the same instance.
* After 5 minutes, or after a restart of the store, the same request issues new licenses. To retry later, first list
  the instance's licenses (`GET /licenses`) to see whether the first request went through.

### Renew an instance

Send the `instanceId` of an instance the account owns, with the same product and environment:

```json
{"product": "pro-apps", "environment": "prod", "instanceId": "1b2b3c4d-...", "duration": "1y"}
```

The new licenses count from the end of the current ones (or from now when they have expired), so renewing early loses
nothing. Some products renew only some of their extensions. The response has the same form as above, and the wiki needs
the new keys.

A renewal keeps the user count, the support level and the licensee of the current license of the instance when the
request leaves them out, so the minimal request above doesn't change them. A customer licensee is kept without sending
its details again. Send a field to change it: `maxUserCount`, `support`, or `licenseeMode` (with `licensee` for a
customer). When the policy doesn't allow a current value anymore (a user count over the new maximum, a support level or
licensee mode that was removed), the policy default is used instead, as for a new instance. An unlimited license stays
unlimited while the policy has no maximum.

The current license of an instance is the latest one among its own licenses: the ones the API issued, the paid and
free licenses that Sales issued, and, for an imported instance, the licenses issued before the import. Trial licenses
that the store issued for the instance id in another way (for example the automatic trial of the customer wiki) are not
taken into account: they don't change the renewal, the keys, the usage or the daily limit.

Instances licensed by Sales before the API can be renewed through the API once XWiki SAS has imported them into the
account. Until then they are refused with `409 instanceNotImported`.

### Add a product to an instance

Send the `instanceId` of an instance the account owns with another product the policy allows. The instance gets one
license per extension of that product, counted from now, and the product is added to the instance (`products`). The
user count, support level and licensee of the current license of the instance are kept, as for a renewal. Later, the
product is renewed like the others, with the same request.

### Promote a test instance to production

When the policy allows it (`mayPromoteTestInstances`), send the `instanceId` of a test instance the account owns with
`"environment": "prod"`:

```json
{"product": "pro-apps", "environment": "prod", "instanceId": "1b2b3c4d-...", "duration": "1y"}
```

* The instance becomes a production instance, for good: it never goes back to test.
* Each extension of the product gets a paid license, counted from now: the rest of the trial is not added.
* The user count, support level and licensee come from the request, or else from the policy defaults, as for a new
  instance: the values of the trial are not kept.
* The production limits apply (`maxActiveProdInstances`, `maxTotalUsers`, the production expiration limit), and the
  instance stops counting as a test instance.
* On the wiki, the paid license is newer than the trial, so it replaces it. Pass the new `keys` to the deployment.
* If the instance has several products, promote each one with its own request. Until then, the others keep their
  trial licenses.

Without the policy flag, and always from production to test, the request is refused with `409 environmentConflict`.

## List licenses: `GET /licenses`

```bash
curl -H "Authorization: Bearer $TOKEN" \
  'https://store.xwiki.com/xwiki/rest/licensing/licenses?environment=prod&activeOnly=true'
```

| Parameter | Description |
|---|---|
| `instanceId` | Only this instance. |
| `environment` | Only the instances of this environment (`prod` or `test`). |
| `product` | Only the instances that hold this product. |
| `activeOnly` | `true` to leave out the expired licenses. `false` by default. |
| `start` | The index of the first instance of the page, from 0. `0` by default. |
| `number` | The maximum number of instances in the page, from 1 to 1000. `100` by default. |

The response is `200`, with the same form as the issue response: all the licenses of each instance, and in `keys` the
latest key of each extension. Use it to fetch the keys again, for example after a renewal done from the store page.

The instances come in creation order, one page at a time. The response also gives `total`, the number of instances
that match the filters, and the `start` and `number` of the page:

```json
{"instances": [...], "total": 240, "start": 100, "number": 100}
```

To read all the instances, request `start=0`, then `start=100`, and so on while `start + number` is less than `total`.
A request with `instanceId` returns at most one instance.

## Get one license: `GET /licenses/{licenseId}`

Returns one license (the `licenses` entry above, with its `key`), or `404` when the account doesn't own it.

## Policy and usage: `GET /policy`

Returns what the account may issue, and its current usage against its limits:

```json
{
  "products": ["pro-apps"],
  "environments": ["prod", "test"],
  "prodDurations": ["1y"],
  "testDurations": ["6m"],
  "maxUserCount": 1000,
  "defaultUserCount": 100,
  "mayChooseInstanceId": false,
  "mayPromoteTestInstances": false,
  "maxBatchSize": 10,
  "licenseeModes": ["partner"],
  "defaultLicenseeMode": "partner",
  "supportLevels": ["silver"],
  "defaultSupport": "silver",
  "maxIssuancesPerDay": 25,
  "maxActiveProdInstances": 50,
  "quotaMode": "alert",
  "usage": {
    "issuancesLast24Hours": 3,
    "activeProdInstances": 12,
    "activeTestInstances": 4,
    "totalUsers": 6400
  }
}
```

A limit that is not set is `null` (no limit); the example leaves those out. An active instance has at least one license that hasn't expired. `totalUsers` sums the user limits of the active production instances only (an unlimited instance counts as the policy's `maxUserCount`, else as the whole `maxTotalUsers`). With
`quotaMode` set to `alert`, XWiki SAS is notified when a volume limit is reached; with `reject`, the requests that would
go over a volume limit are refused.

## Errors

Errors have a JSON body with a stable `code` and a human readable `message`:

```json
{"code": "durationNotAllowed", "message": "The policy doesn't allow the duration [2y] for [prod] licenses."}
```

A `429` error also has `retryAfter`, the number of seconds to wait:

```json
{"code": "rateLimited", "message": "...", "retryAfter": 3600}
```

| Status | Code | Meaning |
|---|---|---|
| 400 | `invalidRequest` | The body is not valid JSON, has an unknown field, or a value is invalid (instance id not a UUID, `count` with `instanceId`, user count 0...). |
| 400 | `unknownProduct` | The product doesn't exist. |
| 400 | `licenseeRequired` | The `customer` mode needs the licensee first name, last name and email. |
| 401 | `unauthenticated` | No credentials, wrong credentials, or a token that is invalid, expired or deleted. |
| 403 | `noPolicy` | The account has no policy. |
| 403 | `policyDisabled` | The policy is disabled. |
| 403 | `productNotAllowed`, `environmentNotAllowed`, `durationNotAllowed`, `supportNotAllowed`, `licenseeNotAllowed` | The value is not allowed by the policy. |
| 403 | `instanceIdNotAllowed` | The account may not choose the id of a new instance. Also returned for an instance of another account, to an account that may not choose instance ids. |
| 403 | `limitExceeded` | A per-request limit: batch size, user count, production expiration limit, or more licenses than the daily limit in one request. |
| 403 | `quotaExceeded` | A volume limit, with `quotaMode` set to `reject`. |
| 404 | `notFound` | The license doesn't belong to the account. |
| 409 | `instanceIdTaken` | The instance belongs to another account (only returned to an account that may choose instance ids). |
| 409 | `environmentConflict` | The instance exists with another environment, and the request is not an allowed promotion (from test to production, with `mayPromoteTestInstances`). |
| 409 | `instanceNotImported` | The instance was licensed before the API and has to be imported by XWiki SAS first. |
| 429 | `rateLimited` | The daily limit is reached. The `Retry-After` header gives the time from which the request fits again, as an HTTP date (for example `Fri, 04 Dec 2026 09:27:20 GMT`). The body also gives it in seconds from now, in `retryAfter`. |
| 500 | `internalError` | A store error. Nothing was issued; retry later or contact XWiki SAS. |

## Using the keys

Each key is a regular license. An administrator can paste it in *Administration > Licenses* of the wiki. A deployment
can also pass the keys to the wiki at startup, if the distribution supports it. Customer wikis don't need to reach the
store: the licenses are checked offline.

## Your account on the store

The account XWiki SAS sets up for you is a user of store.xwiki.com. The same account calls the REST API and signs in to
the store, where it can manage its access tokens and do everything the API does from a page, without a script.

### What the account can do on the store

* Open the page **License Issuing** (`https://store.xwiki.com/xwiki/bin/view/License/API/`), described below. It shows
  only your account's policy, usage and licenses.
* Manage its profile: its password and its access tokens.
* View the store's public pages. It can't edit or comment on them, and it can't see other accounts' licenses or the
  store's internal pages.

### Manage your access tokens

1. Sign in to the store and open your profile (your name, at the top right), then its section *Applications*.
2. Enter an application name that says where the token will be used, for example `deployment pipeline`.
3. Choose an expiration: 7, 30, 60 or 90 days, a date, or never.
4. Click *Create*, and copy the token right away: it is shown only once.

To revoke a token, delete it from the same list; the account's password doesn't change. Use one token per pipeline,
create a new one before the current one expires, and if a token leaks, delete it and tell XWiki SAS. See
[Authentication](#authentication) for how to send it.

### The License Issuing page

The page has four parts. It uses the same checks and limits as the REST API: what the page refuses, the API refuses
too, with the same message.

**Policy and usage.** What XWiki SAS allows your account, and how much of it you use:

* The policy: *Products*, *Environments*, *Production durations* and *Test durations*, *Production licenses end at
  the latest on* (no production license ends after that date, even after a renewal), *Maximum users per instance* and
  *Default users per instance*, *Support levels*, *Licensee*, *Instances per request*, and whether *You can choose the
  instance id* and *You can promote test instances to production*.
* The usage, against its maximum (*No limit* when there is none): *Licenses issued in the last 24 hours*, *Active
  production instances*, *Active test instances* and *Users on production instances*. An instance is active while one
  of its licenses hasn't expired. A value turns orange at 80% of its maximum and red when it reaches it. The line below
  the table says what happens then: either *XWiki SAS is notified when a limit is reached* (your requests are still
  accepted), or *New licenses are refused when they would go over a limit*.

**Licenses.** One line per license of your instances, with the columns *Instance Id*, *Environment*, *Products*,
*Domain*, *Extension Id*, *Type* (`PAID` or `TRIAL`), *User Limit*, *Issue Date*, *Expiration Date* and *Status*
(*Active* or *Expired*). Sort and filter with the column headers, for example type an instance id in the filter of
*Instance Id* to see only that instance. Each line has three actions:

* *Download*: the `.license` file of that license.
* *Copy keys*: copies the **current** keys of the instance (one per extension of its products) to the clipboard, on
  one line separated by commas, ready to be passed to the deployment. This is the same value as `keys` in the API.
* *Renew*: opens the renewal form for the instance (below).

**Issue licenses for new instances.** Each new instance gets one license per extension of the product. The fields:

| Field | Description |
|---|---|
| *Product* | A product of your policy. |
| *Environment* | `prod` instances get paid licenses, `test` instances get trial licenses. A production instance can't become a test instance later. |
| *Number of instances* | How many new instances, at most the *Instances per request* of your policy. |
| *Instance Id* | Only when your policy lets you choose instance ids. Optional: leave it empty to get a generated instance id. |
| *Domain* | Optional. The domain of the instance, for your records; the license doesn't depend on it. |
| *User Limit* | Leave it empty for the default of your policy. |
| *Duration* | One of the durations of your policy for the environment. |
| *Support level* | One of the support levels of your policy. |
| *Licensee* | Who the licenses are issued to: *Your account*, *The customer* (then fill in the customer's first name, last name and email) or *Nobody*, as your policy allows. |

Click *Issue licenses*. The page says *Licenses issued for N instance(s)* and lists the new instance ids, each with
*Copy keys* and *Download keys*. You can also copy the keys later, from the list of licenses.

**Renew an instance.** *Renew* on a line of the list opens the form *Renew an instance*, filled in with the values of
the instance's current license; change only what should change. The new licenses count from the end of the current
ones, so renewing early loses nothing. In the form:

* *Product*: choose another product of your policy to add it to the instance.
* *Environment*, for a test instance whose policy allows promotions: *test (renew)* renews it as a test instance;
  *prod (promote to production)* gives it paid licenses, counted from today. A promoted instance can't go back to test.

Click *Renew*: the page says *The instance is renewed*, and the new keys are in the list. *Cancel* goes back without
renewing.

**When something is refused**, the page shows the reason above the form, with the same message as the REST API (see
[Errors](#errors)). When the daily limit is reached, it says when to try again. If the page says *Your account is not
set up for license issuing* or *License issuing is disabled for your account*, contact XWiki SAS; the licenses already
issued stay valid until they expire.
