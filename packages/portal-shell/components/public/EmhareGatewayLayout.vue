<script setup lang="ts">
// Author: Tinashe K
import EmhareGatewayMasthead from "./EmhareGatewayMasthead.vue";
import { mountedPublicPath } from "../../utils/public-path";
import { portalDestinationUrl, publicGatewayUrl } from "../../utils/portal-routing";
defineProps<{ applicant?: boolean }>();
defineEmits<{ "sign-in": [] }>();
const heroImage = mountedPublicPath("/images/gateway/student-laptop.webp");
const university = "https://www.uz.ac.zw/index.php/";
const students = university + "current-students/";
const terms = publicGatewayUrl() + "information/terms";
const privacy = publicGatewayUrl() + "information/privacy";
const wordmark = mountedPublicPath("/images/brand/emhare-wordmark-blue-gold.png");
</script>
<template>
  <div class="gateway" :class="{ applicant }">
    <EmhareGatewayMasthead :applicant="applicant" @sign-in="$emit('sign-in')" />
    <main>
      <section
        class="hero"
        :id="applicant ? 'admissions' : undefined"
        aria-labelledby="gateway-heading"
        :style="{ '--hero-image': 'url(' + heroImage + ')' }"
      >
        <div class="wrap">
          <h1 id="gateway-heading"><slot name="heading" /></h1>
          <p><slot name="description" /></p>
          <slot name="actions" />
        </div>
      </section>
      <slot />
    </main>
    <footer>
      <div class="wrap foot">
        <div class="logo">
          <img :src="wordmark" alt="eMhare" /><img
            :src="mountedPublicPath('/images/brand/university-of-zimbabwe-logo.png')"
            alt="University of Zimbabwe"
          />
        </div>
        <div>
          <h3>Important links</h3>

          <a v-if="!applicant" :href="students + 'student-affairs/ordinance30'"
            >Student regulations</a
          >
          <a :href="terms">Terms and conditions</a>
          <a :href="privacy">Privacy policy</a>
          <slot name="important-links" />
        </div>
        <div>
          <h3>Find it fast</h3>
          <template v-if="applicant">
            <a href="#how-to-apply">How to apply</a>
            <a href="#before-you-apply">Before you apply</a>
            <NuxtLink to="/help">Business process help</NuxtLink>
          </template>
          <template v-else>
            <a :href="mountedPublicPath('/information/student-email')">Student email</a
            ><a :href="portalDestinationUrl('applicant') + '#how-to-apply'">How to apply</a
            ><a :href="students + 'undergraduates/fees'">Fees and payments</a
            ><a :href="students + 'student-affairs/student-residential-services'">Accommodation</a>
          </template>
        </div>
        <div>
          <h3>University of Zimbabwe</h3>
          <a href="https://www.uz.ac.zw/">www.uz.ac.zw</a>

          <a v-if="applicant" :href="publicGatewayUrl()">eMhare home</a>
          <template v-else>
            <h3>News</h3>
            <a :href="university + 'news/uz-main-news'">News and events</a>
          </template>
        </div>
      </div>
      <div class="base">
        <div class="wrap row">
          © {{ new Date().getFullYear() }} University of Zimbabwe
          <a :href="terms">• &nbsp; Terms and conditions</a><a :href="privacy">• &nbsp; Privacy</a>
        </div>
      </div>
    </footer>
  </div>
</template>
<style scoped>
.gateway {
  --navy: #001f6e;
  --gold: #cb920e;
  --muted: #344256;
  min-height: 100vh;
  background: #ededed;
  color: #212529;
  font:
    16px/1.5 "Helvetica Neue",
    Arial,
    sans-serif;
  overflow-wrap: anywhere;
}
h2,
h3 {
  font-weight: bold;
}
a:hover,
.foot :slotted(a:hover) {
  text-decoration: underline;
}
a:focus-visible,
.foot :slotted(a:focus-visible) {
  outline: 3px solid var(--navy);
  outline-offset: 3px;
}
.wrap {
  width: min(100% - 48px, 1296px);
  margin: auto;
}
.row,
.logo {
  display: flex;
  align-items: center;
}
.hero {
  position: relative;
  isolation: isolate;
  color: #052556;
  background: #c8d4db;
  overflow: hidden;
}
.hero .wrap {
  height: clamp(325px, 22.62vw, 470px);
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding-left: 36px;
}
.hero:after,
.hero:before {
  position: absolute;
  inset: 0;
  content: "";
  z-index: -1;
}
.hero:before {
  background: var(--hero-image) center 51% / cover;
}
.hero:after {
  background: linear-gradient(90deg, #edf4fb 0%, #edf4fbf5 29%, #edf4fbd9 39%, #edf4fb00 58%);
}
h1 {
  font-size: 41px;
  font-weight: 700;
  letter-spacing: 0.1px;
  line-height: 1.16;
}
.hero p {
  font-size: 23px;
  line-height: 1.25;
  font-weight: 400;
  margin-top: 21px;
  max-width: 395px;
}
.logo {
  gap: 15px;
}
.logo img {
  width: auto;
  height: 44px;
}
.logo img + img {
  height: 72px;
  order: 2;
}
.logo:before {
  content: "";
  width: 1px;
  height: 50px;
  background: #acb4c3;
  order: 1;
}
footer {
  background: white;
  color: #333;
}
.foot {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  padding: 48px 0;
  min-height: 240px;
}
.foot .logo {
  height: 80px;
  margin-top: -12px;
  margin-bottom: 18px;
}
.foot > div + div {
  border-left: 1px solid var(--gold);
  padding: 0 12px;
}
.foot h3 {
  font-size: 20px;
  color: var(--navy);
  margin-bottom: 7px;
}
.foot a,
.foot :slotted(a) {
  display: block;
  margin-bottom: 16px;
}
.base {
  background: #303030;
  color: white;
  padding: 25px 0;
}
.base a:focus-visible {
  outline-color: white;
}
.base .row {
  gap: 20px;
  flex-wrap: wrap;
}
@media (max-width: 1150px) {
  .foot {
    grid-template-columns: 1.4fr 1fr 1fr 1fr;
  }
  .hero .wrap {
    padding-left: 12px;
  }
  .hero:after {
    background: linear-gradient(90deg, #eef4fb 0%, #eef4fbf5 43%, #eef4fbdb 51%, transparent 72%);
  }
  .hero p {
    font-size: 21px;
    max-width: 41vw;
  }
  h1 {
    font-size: 36px;
  }
}
@media (max-width: 930px) {
  .foot {
    grid-template-columns: 1fr 1fr;
    gap: 25px;
  }
  .hero p {
    max-width: 46vw;
  }
  .foot > div:nth-child(3) {
    border-left: 0;
    padding-left: 0;
  }
}
@media (max-width: 700px) {
  .wrap {
    width: calc(100% - 32px);
  }
  .hero .wrap {
    height: 325px;
    padding: 20px 0;
    justify-content: flex-end;
  }
  .hero:before {
    background-position: 70% top;
    background-size: auto 68%;
    background-repeat: no-repeat;
  }
  .hero:after {
    background: linear-gradient(0deg, #edf4fb 0%, #edf4fb 46%, #edf4fbe6 53%, transparent 71%);
  }
  h1 {
    font-size: 26px;
  }
  h1 :slotted(br) {
    display: none;
  }
  .hero p {
    font-size: 16px;
    margin-top: 9px;
    max-width: 95%;
  }

  .foot {
    grid-template-columns: 1fr;
    padding: 28px 0;
    gap: 12px;
  }
  .foot > div + div {
    border: 0;
    padding: 0;
  }
  .foot a,
  .foot :slotted(a) {
    margin-bottom: 10px;
  }
  .base .row {
    gap: 10px;
    font-size: 14px;
  }
}
@media (max-width: 375px) {
  .hero .wrap {
    height: 355px;
  }
  .hero:after {
    background: linear-gradient(0deg, #edf4fb 0%, #edf4fb 51%, #edf4fbe6 60%, transparent 75%);
  }
}

.applicant .hero {
  scroll-margin-top: 100px;
}
.applicant .hero .wrap {
  height: auto;
  min-height: clamp(325px, 23vw, 470px);
  padding-block: 32px;
}
.applicant h1 {
  max-width: min(49vw, 510px);
  font-size: clamp(27px, 3.45vw, 41px);
  letter-spacing: -0.02em;
}
.applicant .hero p {
  font-size: clamp(16px, 1.8vw, 21px);
  max-width: min(44vw, 450px);
  margin-top: 14px;
  line-height: 1.35;
}
@media (max-width: 700px) {
  .applicant .hero {
    background: #edf4fb;
    --photo-height: min(45vw, 230px);
  }
  .applicant .hero::before {
    background-size: cover;
    height: var(--photo-height);
    background-position: 70% center;
  }
  .applicant .hero::after {
    height: var(--photo-height);
    background: linear-gradient(0deg, #edf4fb, transparent 35%);
  }
  .applicant .hero .wrap {
    padding-block: var(--photo-height) 24px;
    min-height: 0;
  }
  .applicant .hero p,
  .applicant h1 {
    max-width: none;
  }
}
</style>
