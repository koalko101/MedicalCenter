<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('username','password'); section>
  <#if section = "header">
    <div class="clinic-brand">
      <span class="clinic-brand__mark" aria-hidden="true">+</span>
      <span class="clinic-brand__text"><strong>Medical Center</strong><small>МЕДИЦИНСКИЙ ЦЕНТР</small></span>
    </div>
  <#elseif section = "form">
    <div id="kc-form-wrapper">
      <form id="kc-form-login" action="${url.loginAction}" method="post">
        <h1 class="clinic-login-title">${msg("loginAccountTitle")}</h1>
        <p class="clinic-login-intro">Войдите, чтобы продолжить и управлять записями.</p>
        <#if !(usernameHidden??)>
          <div class="pf-c-form__group">
            <label for="username">${msg("usernameOrEmail")}</label>
            <input id="username" name="username" type="text" value="${(login.username!'')}"
                   autocomplete="username" autofocus aria-invalid="${messagesPerField.existsError('username','password')?c}" />
            <#if messagesPerField.existsError('username','password')>
              <span class="pf-c-form__helper-text pf-m-error">${kcSanitize(messagesPerField.getFirstError('username','password'))?no_esc}</span>
            </#if>
          </div>
        </#if>
        <div class="pf-c-form__group">
          <label for="password">${msg("password")}</label>
          <input id="password" name="password" type="password" autocomplete="current-password"
                 aria-invalid="${messagesPerField.existsError('username','password')?c}" />
        </div>
        <#if realm.rememberMe && !(usernameHidden??)>
          <div class="pf-c-form__group">
            <label><input id="rememberMe" name="rememberMe" type="checkbox" <#if (login.rememberMe)!false>checked</#if> /> ${msg("rememberMe")}</label>
          </div>
        </#if>
        <div class="pf-c-form__group">
          <input id="kc-login" name="login" type="submit" value="${msg("doLogIn")}" />
        </div>
        <#if realm.resetPasswordAllowed>
          <div><a href="${url.loginResetCredentialsUrl}">${msg("doForgotPassword")}</a></div>
        </#if>
      </form>
    </div>
  <#elseif section = "info">
    <#if realm.registrationAllowed && !(registrationDisabled??)>
      <div id="kc-registration-container">
        <span>${msg("noAccount")} <a href="${url.registrationUrl}">${msg("doRegister")}</a></span>
      </div>
    </#if>
  </#if>
</@layout.registrationLayout>
