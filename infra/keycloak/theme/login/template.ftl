<#-- The frame of every page: what it says, next to a wall of tiles. Made from the template of the theme "base", of which
     the scripts are kept as they are. The language is the one of the web app, which names it when it sends somebody here,
     so there is no switch. -->
<#import "footer.ftl" as loginFooter>
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html lang="${lang}" dir="${(realm.internationalizationEnabled && locale.rtl)?then('rtl', 'ltr')}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="robots" content="noindex, nofollow">
    <title>${msg("loginTitle", (realm.displayName!''))}</title>
    <link rel="icon" href="${url.resourcesPath}/img/icon.svg" type="image/svg+xml">
    <#list properties.styles?split(' ') as style>
        <link href="${url.resourcesPath}/${style}" rel="stylesheet">
    </#list>
    <script type="importmap">
        {
            "imports": {
                "rfc4648": "${url.resourcesCommonPath}/vendor/rfc4648/rfc4648.js"
            }
        }
    </script>
    <#if scripts??>
        <#list scripts as script>
            <script src="${script}"></script>
        </#list>
    </#if>
    <script type="module">
        import { startSessionPolling } from "${url.resourcesPath}/js/authChecker.js";

        startSessionPolling(
            "${url.ssoLoginInOtherTabsUrl?no_esc}"
        );
    </script>
    <#if authenticationSession??>
        <script type="module">
            import { checkAuthSession } from "${url.resourcesPath}/js/authChecker.js";

            checkAuthSession(
                "${authenticationSession.authSessionIdHash}"
            );
        </script>
    </#if>
</head>
<body data-page-id="login-${pageId}">
<div class="page">
    <main class="words">
        <div class="logo" dir="ltr">
            <img src="${url.resourcesPath}/img/logo.svg" width="40" height="40" alt="">
            HealthPack
        </div>
        <div class="text">
            <h1 id="kc-page-title"><#nested "header"></h1>
            <#if auth?has_content && auth.showUsername() && !auth.showResetCredentials()>
                <#nested "show-username">
                <p id="kc-username">
                    <bdi id="kc-attempted-username">${auth.attemptedUsername}</bdi>
                    <a id="reset-login" href="${url.loginRestartFlowUrl}">${msg("restartLoginTooltip")}</a>
                </p>
            </#if>
            <#if displayRequiredFields>
                <p>* ${msg("requiredFields")}</p>
            </#if>
            <#-- App-initiated actions should not see warning messages about the need to complete the action during login. -->
            <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
                <p class="message ${message.type}" role="${(message.type == 'error')?then('alert', 'status')}">${kcSanitize(message.summary)?no_esc}</p>
            </#if>
            <#-- Empty, unless this is a demo with a password that everybody may know: infra/production/demo.sh -->
            <#if pageId == "login" && msg("demoPassword")?has_content>
                <p class="message info">${msg("demoPasswordText")} <strong><bdi dir="ltr">${msg("demoPassword")}</bdi></strong></p>
            </#if>

            <#nested "form">

            <#if auth?has_content && auth.showTryAnotherWayLink()>
                <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post">
                    <input type="hidden" name="tryAnotherWay" value="on">
                    <button class="button quiet" type="submit">${msg("doTryAnotherWay")}</button>
                </form>
            </#if>

            <#nested "socialProviders">

            <#if displayInfo>
                <div id="kc-info"><#nested "info"></div>
            </#if>
            <#if pageId == "login" && (client.baseUrl)?has_content>
                <p><a href="${client.baseUrl}">${msg("backToStart")}</a></p>
            </#if>
            <@loginFooter.content/>
        </div>
    </main>
    <div class="wall"></div>
</div>
</body>
</html>
</#macro>
