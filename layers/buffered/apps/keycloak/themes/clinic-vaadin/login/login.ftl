<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('username','password') displayInfo=realm.password && realm.registrationAllowed && !registrationDisabled??; section>
  <#if section = "header">
    Вход в личный кабинет
  <#elseif section = "form">
    <div id="kc-form-wrapper">
      <form id="kc-form-login" action="${url.loginAction}" method="post">
        <p class="clinic-login-intro">Войдите, чтобы продолжить и управлять записями.</p>
        <#if !(usernameHidden??)>
          <div class="pf-c-form__group">
            <label for="username">Электронная почта</label>
            <input id="username" name="username" type="text" value="${(login.username!'')}"
                   autocomplete="username" autofocus aria-invalid="${messagesPerField.existsError('username','password')?c}" />
            <#if messagesPerField.existsError('username','password')>
              <span class="pf-c-form__helper-text pf-m-error">${kcSanitize(messagesPerField.getFirstError('username','password'))?no_esc}</span>
            </#if>
          </div>
        </#if>
        <div class="pf-c-form__group">
          <label for="password">Пароль</label>
          <input id="password" name="password" type="password" autocomplete="current-password"
                 aria-invalid="${messagesPerField.existsError('username','password')?c}" />
        </div>
        <#if realm.rememberMe && !(usernameHidden??)>
          <div class="pf-c-form__group">
            <label><input id="rememberMe" name="rememberMe" type="checkbox" <#if (login.rememberMe)!false>checked</#if> /> ${msg("rememberMe")}</label>
          </div>
        </#if>
        <div class="pf-c-form__group">
          <input id="kc-login" name="login" type="submit" value="Войти" />
        </div>
        <#if realm.resetPasswordAllowed>
          <div><a href="${url.loginResetCredentialsUrl}">Забыли пароль?</a></div>
        </#if>
      </form>
    </div>
  <#elseif section = "info">
    <#if realm.registrationAllowed && !(registrationDisabled??)>
      <div id="kc-registration-container">
        <span>Ещё нет аккаунта? <a href="${url.registrationUrl}">Зарегистрироваться</a></span>
      </div>
    </#if>
  </#if>
</@layout.registrationLayout>
