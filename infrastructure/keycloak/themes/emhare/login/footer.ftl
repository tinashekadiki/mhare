<#-- Author: Tinashe K. Keep the Keycloak form and session templates inherited. -->
<#macro content>
    <div class="emhare-brand">
        <#assign gateway = (client.baseUrl)!"" />
        <#if gateway?has_content>
            <a class="emhare-crest" href="${gateway}">
                <img src="${url.resourcesPath}/img/uz.png" alt="University of Zimbabwe" width="135" height="120">
            </a>
        <#else>
            <img class="emhare-crest" src="${url.resourcesPath}/img/uz.png" alt="University of Zimbabwe" width="135" height="120">
        </#if>
        <div class="emhare-credit">
            <span>${msg("emharePoweredBy")}</span>
            <img src="${url.resourcesPath}/img/emhare.png"
                 alt="eMhare University Information System" width="120" height="43">
        </div>
    </div>
</#macro>
