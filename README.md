# Licensing application

Manage and enforce application licenses for paid extensions

* Project Lead: [Oana-Lavinia Florean](https://github.com/oanalavinia)
* [Documentation & Download](http://store.xwiki.com/xwiki/bin/view/Extension/Licensing+Application)
* [JIRA Issue Tracker](https://github.com/xwikisas/application-licensing/issues)
* [Development Practices](http://dev.xwiki.org/xwiki/bin/view/Community/DevelopmentPractices)
* Minimal XWiki version supported: XWiki 15.10
* License: LGPL 2.1
* Translations: N/A 
* Sonar Dashboard: N/A 
* Continuous Integration Status: [![Build Status](http://ci.xwikisas.com/view/All/job/xwikisas/job/application-licensing/job/master/badge/icon)](http://ci.xwikisas.com/view/All/job/xwikisas/job/application-licensing/job/master/)

## License Issuing API

Since 1.34 the store (`application-licensing-manager`) offers a REST API, and a store page, that let an authorized
account issue, renew and list licenses within a policy set up by XWiki SAS, for example from a deployment pipeline.
Customer wikis are not affected.

* [API reference](docs/license-issuing-api.md): endpoints, request and response JSON, error codes.

Store setup, in short: install `com.xwiki.licensing:application-licensing-manager-ui` on the store. The API signs
licenses with the same configuration as the *Generate License* button (keystore, certificates, key passwords on
`License.Code.LicenseConfig`), and its classes (`License.Code.API.*`) are created when the extension is installed.
Accounts get a policy (`License.Code.API.Policies.<userName>`) that says what they may issue. Access tokens need the
OpenID Connect Token Authenticator. The detailed administration guide for the XWiki SAS store is kept internally.
