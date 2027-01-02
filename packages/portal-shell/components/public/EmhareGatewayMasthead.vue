<script setup lang="ts">
// Author: Tinashe K
import { onBeforeUnmount, onMounted, ref } from "vue";
import { mountedPublicPath } from "../../utils/public-path";
import {
  portalDestinationUrl,
  portalSignInFragment,
  publicGatewayUrl,
} from "../../utils/portal-routing";

const props = defineProps<{ applicant?: boolean }>();
defineEmits<{ "sign-in": [] }>();
const auth = props.applicant ? null : useEmhareAuth();
const signedIn = ref(false);
if (auth) {
  let expiryTimer: number | undefined;
  let revision = 0;
  const refreshSession = async () => {
    const current = ++revision;
    window.clearTimeout(expiryTimer);
    const user = await auth.loadUser().catch(() => null);
    if (current !== revision) return;
    signedIn.value = Boolean(user);
    if (user?.expires_at) {
      expiryTimer = window.setTimeout(
        refreshSession,
        Math.max(1000, user.expires_at * 1000 - Date.now()),
      );
    }
  };
  function sessionChanged(event: StorageEvent) {
    if (event.key?.startsWith("oidc.user:")) void refreshSession();
  }
  onMounted(() => {
    void refreshSession();
    window.addEventListener("focus", refreshSession);
    window.addEventListener("pageshow", refreshSession);
    window.addEventListener("storage", sessionChanged);
  });
  onBeforeUnmount(() => {
    revision++;
    window.clearTimeout(expiryTimer);
    window.removeEventListener("focus", refreshSession);
    window.removeEventListener("pageshow", refreshSession);
    window.removeEventListener("storage", sessionChanged);
  });
}
const portals = [
  {
    title: "Applicants",
    action: "Apply or track an application",
    href: props.applicant ? "#admissions" : portalDestinationUrl("applicant"),
    current: props.applicant,
  },
  {
    title: "Students",
    action: "Open student portal",
    href: portalDestinationUrl("student") + portalSignInFragment,
  },
  {
    title: "Staff & Faculty",
    action: "Open staff portal",
    href: portalDestinationUrl("staff") + portalSignInFragment,
  },
];
</script>
<template>
  <header class="gateway-header">
    <div class="header-row">
      <a class="brand" :href="publicGatewayUrl()" aria-label="eMhare home">
        <img
          data-emhare-product-logo
          :src="mountedPublicPath('/images/brand/emhare-wordmark-blue-gold.png')"
          alt="eMhare"
        />
        <img
          data-emhare-institution-logo
          :src="mountedPublicPath('/images/brand/university-of-zimbabwe-logo.png')"
          alt="University of Zimbabwe"
        />
      </a>
      <div v-if="applicant" class="utilities">
        <a class="email guide" href="#how-to-apply">How to apply</a>
        <button type="button" class="login" @click="$emit('sign-in')">Sign in</button>
      </div>
      <div v-else class="utilities">
        <a
          class="email"
          :href="mountedPublicPath('/information/student-email')"
          aria-label="Student Email"
          title="Student Email"
        >
          <svg
            aria-hidden="true"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
          >
            <rect width="20" height="16" x="2" y="4" rx="2" />
            <path d="m3 6 9 6 9-6" />
          </svg>
          <span>Student Email</span>
        </a>
        <button v-if="signedIn && auth" type="button" class="login" @click="auth.logout()">
          Logout
        </button>
        <button v-else type="button" popovertarget="gateway-login" class="login">Login</button>
      </div>
    </div>
  </header>
  <nav id="portal-access" class="portal-bar" aria-label="Portals">
    <div>
      <a
        v-for="portal in portals"
        :key="portal.title"
        :href="portal.href"
        :aria-current="portal.current ? 'page' : undefined"
      >
        <strong>{{ portal.title }}</strong>
        <span>{{ portal.action }}</span>
      </a>
    </div>
  </nav>
  <div v-if="!applicant && !signedIn" popover id="gateway-login" aria-label="Choose your portal">
    <a v-for="portal in portals" :key="portal.title" :href="portal.href">{{ portal.title }}</a>
  </div>
</template>
<style scoped>
.gateway-header,
.portal-bar {
  font:
    16px/1.5 "Helvetica Neue",
    Arial,
    sans-serif;
  background: white;
  color: #001f6e;
}
.header-row,
.brand,
.utilities,
.email {
  display: flex;
  align-items: center;
}
.header-row {
  width: min(100% - 48px, 1296px);
  margin: auto;
  justify-content: space-between;
  height: 104px;
}
.brand {
  gap: 15px;
}
.brand img {
  height: 54px;
  width: auto;
}
.brand:before {
  content: "";
  width: 1px;
  height: 50px;
  background: #acb4c3;
  order: 1;
}
.brand img + img {
  order: 2;
  height: 88px;
}
.utilities {
  gap: min(3vw, 48px);
  position: relative;
}
.email,
.login {
  text-transform: uppercase;
  white-space: nowrap;
  cursor: pointer;
}
.email {
  gap: 8px;
  font-weight: 700;
}
.email svg {
  border: 1px solid;
  border-radius: 50%;
  width: 28px;
  height: 28px;
  padding: 5px;
}
.login {
  background: #001f6e;
  color: white;
  border-radius: 40px;
  padding: 19px 49px;
}
.login:hover {
  background: #123d8e;
}
#gateway-login {
  position: fixed;
  inset: 82px max(24px, (100% - 1296px)/2) auto auto;
  background: white;
  color: #001f6e;
  width: 245px;
  border-bottom: 4px solid #cb920e;
  box-shadow: 0 6px 20px #00104430;
  margin: 0;
}
#gateway-login a {
  display: block;
  padding: 14px 20px;
  font-weight: 600;
}
#gateway-login a + a {
  border-top: 1px solid #ddd;
}
#gateway-login a:hover {
  background: #f1f4fa;
}
.email:hover {
  text-decoration: underline;
}
.portal-bar {
  position: sticky;
  top: 0;
  z-index: 9;
  background: #001f6e;
  color: white;
  border-bottom: 4px solid #cb920e;
}
.portal-bar > div {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  max-width: 1254px;
  margin: auto;
}
.portal-bar a {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 11px 8px;
  gap: 3px;
  color: white;
  text-align: center;
  line-height: 1.35;
}
.portal-bar a + a {
  border-left: 1px solid #ffffff54;
}
.portal-bar strong {
  font-size: 18px;
}
.portal-bar span {
  color: #e8f0ff;
  font-weight: 500;
  font-size: 15px;
}
.portal-bar a[aria-current] {
  position: relative;
  background: #133d89;
}
.portal-bar a[aria-current]::after {
  content: "";
  position: absolute;
  bottom: 0;
  border: 7px solid transparent;
  border-bottom-color: #cb920e;
}
.portal-bar a:is(:hover, :focus-visible) {
  background: #123d8e;
}
.portal-bar a:focus-visible {
  outline: 3px solid #ffda78;
  outline-offset: -4px;
}
.gateway-header :is(a, button):focus-visible,
#gateway-login a:focus-visible {
  outline: 3px solid #001f6e;
  outline-offset: 3px;
}
#gateway-login a:focus-visible {
  outline-offset: -3px;
}
@media (max-width: 1150px) {
  .utilities {
    gap: 18px;
    font-size: 14px;
  }
  .login {
    padding: 15px 30px;
  }
}
@media (max-width: 700px) {
  .header-row {
    height: 82px;
    width: calc(100% - 32px);
  }
  .brand img {
    height: 44px;
  }
  .brand img + img {
    height: 71px;
  }
  .utilities {
    font-size: 12px;
    gap: 8px;
  }
  .email {
    gap: 4px;
  }
  .login {
    padding: 12px 17px;
  }
  .portal-bar > div {
    grid-template-columns: 1.1fr 1fr 1.1fr;
  }
  .portal-bar a {
    justify-content: flex-start;
    padding: 10px 4px;
    gap: 4px;
  }
  .portal-bar strong {
    font-size: 14px;
  }
  .portal-bar span {
    font-size: 13px;
  }
  #gateway-login {
    top: 65px;
    right: 16px;
  }
}
@media (max-width: 510px) {
  .guide,
  .email span {
    display: none;
  }
  .email svg {
    width: 35px;
    height: 35px;
    padding: 8px;
  }
  .email {
    min-height: 44px;
  }
  .brand {
    gap: 8px;
  }
  .brand img {
    height: clamp(31px, 9.2vw, 44px);
  }
  .brand img + img {
    height: clamp(51px, 15vw, 71px);
  }
  .brand:before {
    height: 38px;
  }
  .login {
    padding: 11px 14px;
  }
  .header-row {
    width: calc(100% - 24px);
  }
}
@media (max-width: 370px) {
  .portal-bar strong {
    font-size: 13px;
  }
  .portal-bar a {
    padding-inline: 2px;
  }
}
</style>
