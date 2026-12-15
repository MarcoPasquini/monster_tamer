<#import "footer.ftl" as loginFooter>
<#import "theme-resources.ftl" as themeResourceTags>
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html class="${properties.kcHtmlClass!}" lang="${lang}"<#if realm.internationalizationEnabled> dir="${(locale.rtl)?then('rtl','ltr')}"</#if>>
<head>
    <meta charset="utf-8">
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
    <#if properties.meta?has_content>
        <#list properties.meta?split(' ') as meta>
            <meta name="${meta?split('==')[0]}" content="${meta?split('==')[1]}"/>
        </#list>
    </#if>
    <title>${title!}</title>
    <#if themeResources?? && themeResources.favicons?has_content>
        <@themeResourceTags.renderFavicons themeResources.favicons url.resourcesPath />
    <#else>
        <link rel="icon" href="${url.resourcesPath}/img/favicon.ico" />
    </#if>
    <#if themeResources?? && themeResources.stylesCommon?has_content>
        <@themeResourceTags.renderStyles themeResources.stylesCommon url.resourcesCommonPath />
    <#elseif properties.stylesCommon?has_content>
        <#list properties.stylesCommon?split(' ') as style>
            <link href="${url.resourcesCommonPath}/${style}" rel="stylesheet" />
        </#list>
    </#if>
    <#if themeResources?? && themeResources.styles?has_content>
        <@themeResourceTags.renderStyles themeResources.styles url.resourcesPath />
    <#elseif properties.styles?has_content>
        <#list properties.styles?split(' ') as style>
            <link href="${url.resourcesPath}/${style}" rel="stylesheet" />
        </#list>
    </#if>
    <#if themeResources?? && themeResources.scripts?has_content>
        <@themeResourceTags.renderScripts themeResources.scripts url.resourcesPath "text/javascript" />
    <#elseif properties.scripts?has_content>
        <#list properties.scripts?split(' ') as script>
            <script src="${url.resourcesPath}/${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <script type="importmap">
        {
            "imports": {
                "rfc4648": "${url.resourcesCommonPath}/vendor/rfc4648/rfc4648.js"
            }
        }
    </script>
    <script src="${url.resourcesPath}/js/menu-button-links.js" type="module"></script>
    <#if scripts??>
        <#list scripts as script>
            <script src="${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <script type="module">
        <#outputformat "JavaScript">
        import { startSessionPolling } from ${(url.resourcesPath + "/js/authChecker.js")?c};
        startSessionPolling(${url.ssoLoginInOtherTabsUrl?c});
        </#outputformat>
    </script>
    <script type="module">
        document.addEventListener("click", (event) => {
            const link = event.target.closest("a[data-once-link]");
            if (!link) return;
            if (link.getAttribute("aria-disabled") === "true") {
                event.preventDefault();
                return;
            }
            const { disabledClass } = link.dataset;
            if (disabledClass) link.classList.add(...disabledClass.trim().split(/\s+/));
            link.setAttribute("role", "link");
            link.setAttribute("aria-disabled", "true");
        });
    </script>
    <#if authenticationSession??>
        <script type="module">
            <#outputformat "JavaScript">
            import { checkAuthSession } from ${(url.resourcesPath + "/js/authChecker.js")?c};
            checkAuthSession(${authenticationSession.authSessionIdHash?c});
            </#outputformat>
        </script>
    </#if>
</head>
<body class="${properties.kcBodyClass!} ${bodyClass}" data-page-id="login-${pageId}">
<#assign isRegistration = pageId == "register">
<#assign isLogin = pageId == "login">
<div class="mt-shell">
    <header class="mt-header">
        <div class="mt-brand" aria-label="Monster Tamer">
            <span class="mt-brand-mark" aria-hidden="true">
                <span></span><span></span><span></span><span></span><span></span><span></span><span></span><span></span><span></span>
            </span>
            <span class="mt-brand-name">Monster<br />Tamer</span>
        </div>
        <span class="mt-header-meta">World access / Player identity</span>
    </header>

    <main class="mt-main">
        <aside class="mt-intro">
            <div class="mt-intro-copy">
                <#if isRegistration>
                    <p class="mt-eyebrow">New tamer / Origin record</p>
                    <p class="mt-intro-title">Every legend<br />starts here.</p>
                    <p class="mt-intro-description">A living world of strange signals and untamed creatures is waiting. Create your tamer identity and make your first mark.</p>
                <#elseif isLogin>
                    <p class="mt-eyebrow">Returning tamer / Field recall</p>
                    <p class="mt-intro-title">Return to<br />the unknown.</p>
                    <p class="mt-intro-description">Your team is waiting beyond the signal. Re-enter the field, reunite your collection, and chase the next encounter.</p>
                <#else>
                    <p class="mt-eyebrow">Player identity / Secure channel</p>
                    <p class="mt-intro-title">The field<br />is waiting.</p>
                    <p class="mt-intro-description">Complete this secure identity step to continue your journey and reconnect with your collection.</p>
                </#if>
            </div>
            <svg class="mt-instrument" viewBox="0 0 520 190" fill="none" aria-hidden="true">
                <g stroke="currentColor" stroke-width="1">
                    <path opacity="0.22" d="M0 132C54 132 57 83 110 83C163 83 172 153 226 153C280 153 285 46 342 46C399 46 407 114 520 114" />
                    <path opacity="0.12" d="M0 157C62 157 73 112 126 112C179 112 184 176 245 176C306 176 315 76 374 76C433 76 444 139 520 139" />
                    <path opacity="0.3" stroke-dasharray="4 7" d="M22 26H498M22 174H498M60 12V178M460 12V178" />
                    <circle cx="314" cy="91" r="61" opacity="0.35" />
                    <circle cx="314" cy="91" r="39" opacity="0.5" stroke-dasharray="3 5" />
                    <g class="mt-instrument-orbit">
                        <circle cx="314" cy="91" r="75" opacity="0.22" stroke-dasharray="34 18 4 18" />
                        <circle cx="314" cy="16" r="3" fill="currentColor" stroke="none" />
                    </g>
                    <path d="M314 13V169M236 91H392" opacity="0.28" />
                    <rect x="309" y="86" width="10" height="10" fill="currentColor" stroke="none" />
                    <path d="M73 48H119M73 56H101M415 151H465M433 159H465" opacity="0.5" />
                </g>
                <line class="mt-instrument-scan" x1="229" y1="91" x2="399" y2="91" stroke="currentColor" stroke-width="1" />
            </svg>
        </aside>

        <section class="mt-access">
            <div class="mt-access-panel">
                <header class="mt-form-header">
                    <#if realm.internationalizationEnabled && locale.supported?size gt 1>
                        <div class="${properties.kcLocaleMainClass!}" id="kc-locale">
                            <div id="kc-locale-wrapper" class="${properties.kcLocaleWrapperClass!}">
                                <div id="kc-locale-dropdown" class="menu-button-links ${properties.kcLocaleDropDownClass!}">
                                    <button tabindex="1" id="kc-current-locale-link" aria-label="${msg("languages")}" aria-haspopup="true" aria-expanded="false" aria-controls="language-switch1">${locale.current}</button>
                                    <ul role="menu" tabindex="-1" aria-labelledby="kc-current-locale-link" aria-activedescendant="" id="language-switch1" class="${properties.kcLocaleListClass!}">
                                        <#assign i = 1>
                                        <#list locale.supported as l>
                                            <li class="${properties.kcLocaleListItemClass!}" role="none">
                                                <a role="menuitem" id="language-${i}" class="${properties.kcLocaleItemClass!}" href="${l.url}">${l.label}</a>
                                            </li>
                                            <#assign i++>
                                        </#list>
                                    </ul>
                                </div>
                            </div>
                        </div>
                    </#if>
                    <p class="mt-form-kicker"><#if isRegistration>Account registration<#elseif isLogin>Account authentication<#else>Secure identity portal</#if></p>
                    <#if displayRequiredFields>
                        <p class="mt-required-note"><span class="required" aria-hidden="true">*</span> ${msg("requiredFields")}</p>
                    </#if>
                    <#if !(auth?has_content && auth.showUsername() && !auth.showResetCredentials())>
                        <h1 id="kc-page-title"><#nested "header"></h1>
                    <#else>
                        <#nested "show-username">
                        <div id="kc-username" class="${properties.kcFormGroupClass!}">
                            <label id="kc-attempted-username">${auth.attemptedUsername}</label>
                            <a id="reset-login" href="${url.loginRestartFlowUrl}" aria-label="${msg("restartLoginTooltip")}">${msg("restartLoginTooltip")}</a>
                        </div>
                    </#if>
                </header>

                <div id="kc-content">
                    <div id="kc-content-wrapper">
                        <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
                            <div class="alert-${message.type} ${properties.kcAlertClass!}" role="${(message.type == 'error')?then('alert','status')}">
                                <span class="${properties.kcAlertTitleClass!}">${kcSanitize(message.summary)?no_esc}</span>
                            </div>
                        </#if>

                        <#nested "form">

                        <#if auth?has_content && auth.showTryAnotherWayLink()>
                            <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post">
                                <div class="${properties.kcFormGroupClass!}">
                                    <input type="hidden" name="tryAnotherWay" value="on" />
                                    <a href="#" id="try-another-way" onclick="document.forms['kc-select-try-another-way-form'].requestSubmit();return false;">${msg("doTryAnotherWay")}</a>
                                </div>
                            </form>
                        </#if>

                        <#if switchOrganizationEnabled?? && switchOrganizationEnabled>
                            <form id="kc-switch-organization-form" action="${url.loginAction}" method="post">
                                <div class="${properties.kcFormGroupClass!}">
                                    <input type="hidden" name="switchOrganization" value="true" />
                                    <a href="#" id="switch-organization" onclick="document.forms['kc-switch-organization-form'].requestSubmit();return false;">${msg("doSwitchOrganization")}</a>
                                </div>
                            </form>
                        </#if>

                        <#nested "socialProviders">

                        <#if displayInfo>
                            <div id="kc-info" class="${properties.kcSignUpClass!}">
                                <div id="kc-info-wrapper" class="${properties.kcInfoAreaWrapperClass!}">
                                    <#nested "info">
                                </div>
                            </div>
                        </#if>
                    </div>
                </div>
                <@loginFooter.content/>
                <p class="mt-security-note">Credentials are entered only in Keycloak. Game tokens remain in memory.</p>
            </div>
        </section>
    </main>

    <footer class="mt-footer">
        <span>Monster Tamer / Field access</span>
        <span>OAuth 2.0 · PKCE / S256</span>
    </footer>
</div>
</body>
</html>
</#macro>
