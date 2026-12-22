<#-- Đè template keycloak.v2 (Keycloak 26.8): đổi hoặc đặt lại mật khẩu luôn huỷ các phiên khác (FR-003).
     Rà lại file này khi nâng Keycloak. -->
<#macro logoutOtherSessions>
    <input type="hidden" name="logout-sessions" value="on" />
</#macro>
