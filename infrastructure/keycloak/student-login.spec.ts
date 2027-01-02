// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { createHash, randomBytes, randomUUID } from "node:crypto";

test("a converted student can use either identifier with the original password", async ({
  browser,
  request,
}) => {
  const root = process.env.KEYCLOAK_URL || "http://localhost:8099";
  const secret = process.env.CORE_IDENTITY_KEYCLOAK_CLIENT_SECRET;
  test.skip(
    !secret || !["localhost", "127.0.0.1"].includes(new URL(root).hostname),
    "Only provision synthetic users in a local Keycloak realm",
  );
  const protocol = root + "/realms/emhare/protocol/openid-connect";
  const grant = await request.post(protocol + "/token", {
    form: {
      grant_type: "client_credentials",
      client_id: "emhare-core-identity-provisioner",
      client_secret: secret!,
    },
  });
  expect(grant.ok()).toBeTruthy();
  const headers = { Authorization: "Bearer " + (await grant.json()).access_token };
  const email = randomUUID() + "@example.test";
  const password = randomBytes(18).toString("hex") + "A!";
  const number = "FR27" + (randomBytes(2).readUInt16BE() % 10000).toString().padStart(4, "0") + "A";
  const users = root + "/admin/realms/emhare/users";
  const created = await request.post(users, {
    headers,
    data: {
      username: email,
      email,
      firstName: "Test",
      lastName: "Student",
      enabled: true,
      emailVerified: true,
      credentials: [{ type: "password", value: password, temporary: false }],
    },
  });
  expect(created.status()).toBe(201);
  const account = users + "/" + created.headers().location!.split("/").pop();
  try {
    const renamed = await request.put(account, { headers, data: { username: number } });
    expect(renamed.status()).toBe(204);
    const saved = await (await request.get(account, { headers })).json();
    expect(saved.username.toUpperCase()).toBe(number);
    expect(saved.email).toBe(email);
    expect(saved.emailVerified).toBe(true);
    const callback = "http://localhost:3002/auth/callback";
    const verifier = randomBytes(32).toString("base64url");
    const params = new URLSearchParams({
      client_id: "emhare-web",
      redirect_uri: callback,
      response_type: "code",
      scope: "openid email",
      code_challenge_method: "S256",
      code_challenge: createHash("sha256").update(verifier).digest("base64url"),
    });
    for (const identifier of [number, email]) {
      const context = await browser.newContext();
      const page = await context.newPage();
      await page.route(callback + "**", (route) => route.fulfill({ body: "Signed in" }));
      await page.goto(protocol + "/auth?" + params);
      await page.locator("#username").fill(identifier);
      await page.locator("#password").fill(password);
      const redirect = page.waitForRequest((req) => req.url().startsWith(callback + "?"), {
        timeout: 10000,
      });
      await page.locator("#kc-login").click();
      const code = new URL((await redirect).url()).searchParams.get("code");
      expect(code).toBeTruthy();
      const exchange = await request.post(protocol + "/token", {
        form: {
          grant_type: "authorization_code",
          code: code!,
          client_id: "emhare-web",
          code_verifier: verifier,
          redirect_uri: callback,
        },
      });
      expect(exchange.ok()).toBeTruthy();
      const userHeaders = { Authorization: "Bearer " + (await exchange.json()).access_token };
      const info = await request.get(protocol + "/userinfo", {
        headers: userHeaders,
      });
      expect((await info.json()).sub).toBe(saved.id);
      const profile = await context.newPage();
      const self = root + "/realms/emhare/account/";
      await profile.goto(self);
      await expect(profile.locator("#username")).toHaveValue(saved.username);
      await expect(profile.locator("#username")).not.toBeEditable();
      // Submit the account console form with a different username to verify server enforcement.
      await profile.route(self + "**", async (route) => {
        const update = route.request();
        if (update.method() !== "POST") return route.continue();
        await route.continue({
          postData: JSON.stringify({
            ...update.postDataJSON(),
            username: "unapproved-" + randomUUID(),
          }),
        });
      });
      await profile.locator("#firstName").fill(identifier === email ? "Second" : "First");
      const submission = profile.waitForResponse(
        (response) => response.url().startsWith(self) && response.request().method() === "POST",
        { timeout: 5000 },
      );
      await profile.getByRole("button", { name: "Save", exact: true }).click({ timeout: 4000 });
      const status = (await submission).status();
      expect(status).toBe(400);
      expect((await (await request.get(account, { headers })).json()).username).toBe(
        saved.username,
      );
      await context.close();
    }
  } finally {
    expect((await request.delete(account, { headers })).status()).toBe(204);
  }
});
