const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { request } = require("playwright-core");
const crypto = require("node:crypto");

function totp(secret) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  let bits = 0, value = 0;
  const bytes = [];
  for (const letter of secret.replace(/=+$/, "")) {
    value = (value << 5) | alphabet.indexOf(letter);
    bits += 5;
    if (bits >= 8) {
      bits -= 8;
      bytes.push((value >>> bits) & 255);
    }
  }
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30000)));
  const digest = crypto.createHmac("sha1", Buffer.from(bytes)).update(counter).digest();
  const offset = digest[digest.length - 1] & 15;
  return String((digest.readUInt32BE(offset) & 0x7fffffff) % 1000000).padStart(6, "0");
}

module.exports = async function onboarding(browser, origin, checkout) {
  const timezoneId = process.env.GG_BROWSER_ZONE || "Asia/Kolkata";
  const password = process.env.TEST_LOGIN;
  const address = (role) => role + "@example.invalid";
  const mail = (role) =>
    fs.readFileSync(path.join(process.env.TEST_MAILBOX, address(role)), "utf8");
  const reviewerContext = process.env.GG_DOCUMENT_UI === "true"
    ? await browser.newContext({baseURL:origin,viewport:{width:1366,height:850}})
    : null;
  async function account(role) {
    const context = role==="admin" && reviewerContext
      ? reviewerContext.request
      : await request.newContext({ baseURL: origin });
    let token;
    async function api(url, method = "GET", data, expected) {
      const headers = {};
      if (method !== "GET") {
        const csrf = await (await context.get("/api/v1/auth/csrf")).json();
        headers[csrf.headerName] = csrf.token;
      }
      if (token) headers.Authorization = "Bearer " + token;
      const res = await context.fetch("/api/v1" + url, {
        method,
        data,
        headers,
      });
      const body = await res.text();
      if (Array.isArray(expected) && expected.includes(res.status())) return res.status();
      if (expected ? res.status() !== expected : !res.ok())
        throw Error(
          method +
            " " +
            url +
            " HTTP " +
            res.status() +
            " " +
            body.slice(0, 210),
        );
      return body ? JSON.parse(body) : null;
    }
    const email = address(role);
    if (role !== "admin") {
      await api("/auth/register", "POST", {
        email,
        fullName: "Salon " + role,
        password,
        role: role === "another" ? "OWNER" : role.toUpperCase(),
        termsAccepted: true,
      });
      const otp = mail(role).match(/code is (\d{6})/)[1];
      await api("/auth/verify-email", "POST", { email, otp });
    }
    token = (await api("/auth/login", "POST", { identifier: email, password }))
      .accessToken;
    if (role === "admin") {
      const pending = await api("/admin/mfa/status");
      assert.equal(pending.allowlisted, true);
      assert.equal(pending.enrolled, false);
      const setup = await api("/admin/mfa/enroll", "POST", {});
      const verified = await api("/admin/mfa/enroll/confirm", "POST", { code: totp(setup.secret) });
      token = verified.token.accessToken;
      assert.equal((await api("/admin/mfa/status")).enrolled, true);
    }
    return api;
  }
  const fixture={name:"salon.png",mimeType:"image/png",buffer:Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=","base64")};
  async function uploadPhotos(page,title,total=1){
    const editor=page.getByRole("region",{name:title,exact:true});
    await editor.locator("input[type=file]").setInputFiles(Array.from({length:total},()=>fixture));
    const finished=page.waitForResponse(r=>r.url().endsWith("/finish")&&r.status()===200);
    await editor.getByRole("button",{name:"Upload "+total,exact:true}).click();
    await finished;
    await editor.getByRole("button",{name:"Delete",exact:true}).nth(total-1).waitFor();
    await fits(page);
  }
  const storedCollections = new Map();
  async function replacePhoto(page,title,api,kind,target) {
    const destination={kind,target,...(kind==="AVATAR"?{}:{shop:id})};
    const list=async()=> (await api("/media?"+new URLSearchParams(destination))).items.map(i=>i.id);
    const before=await list();
    const index=before.length-1;
    assert.ok(index>=0);
    const denied=await outsider("/media","POST",{...destination,replace:before[index],bytes:fixture.buffer.length,format:"png"},[403,404]);
    assert.ok([403,404].includes(denied));
    const editor=page.getByRole("region",{name:title,exact:true});
    if(index)await editor.getByRole("button",{name:"Replace photo "+(index+1)}).click();
    await uploadPhotos(page,title);
    const after=await list();
    assert.equal(after.length,before.length);
    assert.notEqual(after[index],before[index]);
    assert.deepEqual(after.slice(0,index),before.slice(0,index));
    storedCollections.set(title,{list,after});
    console.log("Verified media replacement and cross-account denial",kind);
  }
  async function deletePhoto(page,title,count){
    const editor=page.getByRole("region",{name:title,exact:true});
    const {list,after}=storedCollections.get(title);
    assert.deepEqual(await list(),after);
    const buttons=editor.getByRole("button",{name:"Delete",exact:true});
    await buttons.nth(count-1).waitFor();
    page.once("dialog",dialog=>dialog.accept());
    const deleted=page.waitForResponse(r=>r.request().method()==="DELETE" && r.url().includes("/media/") && r.ok());
    await buttons.last().click();
    await deleted;
    await buttons.nth(count-1).waitFor({state:"detached"});
    assert.deepEqual(await list(),after.slice(0,-1));
    await fits(page);
  }
  async function login(role, width, legacy = false) {
    const page = await browser.newPage({
      timezoneId,
      viewport: { width, height: 850 },
    });
    page.setDefaultTimeout(12500);
    await checkout(page, origin);
    await page.route("https://uploads.invalid/view",route=>route.fulfill({
      status:200,contentType:"image/png",body:fixture.buffer
    }));
    page.on("response", (res) => {
      if (res.status() >= 400)
        console.log("UI HTTP", res.status(), new URL(res.url()).pathname);
    });
    if (legacy) {
      const root = path.resolve(process.env.RC_LEGACY_DIST);
      await page.route(origin + "/**", route => {
        const url = new URL(route.request().url());
        if (url.pathname.startsWith("/api/")) return route.continue();
        const file = path.resolve(root, "." + url.pathname);
        if (!file.startsWith(root + path.sep)) return route.abort();
        return route.fulfill({path: fs.existsSync(file) && fs.statSync(file).isFile() ? file : path.join(root, "index.html")});
      });
    }
    await page.goto(origin + "/login");
    await page.locator("input[type=email]").fill(address(role));
    await page.locator("input[type=password]").fill(password);
    await page.locator("button[type=submit]").first().click();
    await page.waitForURL(
      role === "customer" ? "**/account/bookings" : "**/"+role+"/dashboard",
    );
    return page;
  }
  async function fits(page) {
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth + 1,
      ),
      "Mobile overflow at " + page.url(),
    );
  }
  const owner = await account("owner");
  const outsider = await account("another");
  const { id, slug } = await owner("/owner/shops", "POST", {
    name: "Papermind Test",
    shopType: "GENTS",
    contactEmail: address("owner"),
  });
  const root = "/owner/shops/" + id;
  const hours = {
    days: Array.from({ length: 7 }, (_, i) => ({
      dayOfWeek: i + 1,
      closed: false,
      intervals: [{ startTime: "09:00", endTime: "18:00" }],
    })),
  };
  const report = () => owner("/visits/readiness/" + id + "/details");
  const missing = async (code) =>
    assert.ok(
      (await report()).checks.some((c) => c.code === code && !c.ready),
      code,
    );
  await owner(root + "/address", "PUT", {
    addressLine1: "12 Main Road",
    locality: "Wright Town",
    city: "Jabalpur",
    state: "Madhya Pradesh",
    postalCode: "482001",
    timezone: "Asia/Kolkata",
  });
  await owner(root + "/business-hours", "PUT", hours);
  await owner(root + "/submit", "POST", {});
  await missing("PUBLICATION");
  const admin = await account("admin");
  await admin("/admin/shops/" + id + "/approve", "POST", {
    reason: "Fixture review complete",
  });
  assert.equal((await report()).published, true);
  await missing("BOOKABLE_STAFF");
  console.log("Verified registration, OTP, publication and incomplete setup");
  const panel = await login("owner", 390);
  const button = (page, name) =>
    page.getByRole("button", { name, exact: true }).first();
  await panel.getByText("Yes, add me as a barber", { exact: true }).click();
  await panel.getByLabel("Display name").fill("Owner Barber");
  await panel.getByLabel("Accept online bookings as a barber").check();
  await button(panel, "Save").click();
  await panel.getByText("Owner Barber", { exact: true }).first().waitFor();
  const [self] = await owner(root + "/staff");
  assert.ok(self.bookable);
  const service = {
    name: "Signature cut",
    category: "HAIR",
    featured: false,
    displayOrder: 0,
    price: 200,
    duration: 30,
    buffer: 5,
    status: "ACTIVE",
  };
  const item = await owner(root + "/services", "POST", service);
  const chair = { number: 1, name: "Front", status: "ACTIVE" };
  const seat = await owner(root + "/chairs", "POST", chair);
  const link = (who) => root + "/staff/" + who + "/services/" + item.id;
  const schedule = (who) => root + "/staff/" + who + "/schedule";
  await owner(link(self.id), "PUT", { active: false });
  await missing("ASSIGNMENTS");
  await button(panel, "Assignments").click();
  await panel.getByLabel("Offer this service").selectOption("yes");
  await button(panel, "Save assignment").click();
  await panel.getByText(/Assigned · Save each/).waitFor();
  await missing("SHIFTS");
  await button(panel, "Schedule").click();
  await button(panel, "Copy salon business hours").click();
  const save = panel.waitForResponse(
    (r) =>
      r.url().endsWith(schedule(self.id)) && r.request().method() === "PUT",
  );
  await button(panel, "Save schedule").click();
  const saved = await save;
  if (!saved.ok())
    throw Error(
      JSON.stringify(saved.request().postDataJSON().windows[0]) +
        " " +
        (await saved.text()).slice(0, 180),
    );
  assert.equal((await owner(schedule(self.id))).windows.length, 7);
  assert.ok((await report()).ready);
  await panel.goto(origin + "/owner/dashboard");
  await panel.getByText("7 of 7 steps complete").waitFor();
  await fits(panel);
  console.log(
    "Verified owner-only setup, assignment, copied shifts and mobile checklist",
  );
  await panel.getByText(/Manage photos · Papermind/).click();
  if (process.env.GG_DOCUMENT_UI === "true") {
    const docs = panel.locator("details").filter({hasText:"Verification · Papermind"});
    await docs.locator("summary").click();
    await button(docs,"View private verification documents").click();
    await docs.getByLabel("Document category").selectOption("OTHER");
    await docs.getByLabel("Verification document",{exact:true}).setInputFiles(fixture);
    await button(docs,"Submit document").click();
    await docs.getByText(/PENDING.*Scan CLEAN/).waitFor();
    await fits(panel);
    // Reuse the administrator's existing refresh cookie without a second password login.
    const reviewer = await reviewerContext.newPage();
    reviewer.setDefaultTimeout(12500);
    await reviewer.route("**/*",route=>route.request().url().startsWith(origin+"/")?route.continue():route.abort());
    await reviewer.goto(origin + "/admin/approvals/" + id);
    await button(reviewer,"View private verification documents").click();
    await reviewer.getByText(/PENDING.*Scan CLEAN/).waitFor();
    const pendingDownload = reviewer.waitForEvent("download");
    await button(reviewer,"Download").click();
    const download = await pendingDownload;
    assert.equal(download.suggestedFilename(),"verification.png");
    assert.deepEqual(fs.readFileSync(await download.path()),fixture.buffer);
    await download.delete();
    await button(reviewer,"Approve document").click();
    await reviewer.getByText(/APPROVED.*Scan CLEAN/).waitFor();
    await reviewer.close();
    await button(docs,"Refresh private documents").click();
    await docs.getByText(/APPROVED.*Scan CLEAN/).waitFor();
    await button(docs,"Replace").click();
    await docs.getByLabel("Verification document",{exact:true}).setInputFiles(fixture);
    await button(docs,"Submit replacement").click();
    await docs.getByText(/PENDING.*Scan CLEAN/).waitFor();
    panel.once("dialog",dialog=>dialog.accept());
    await button(docs,"Revoke").click();
    await docs.getByText("No documents available.").waitFor();
    await docs.locator("summary").click();
    console.log("Verified synthetic document upload, reviewer download, approval, replacement and revocation");
  }
  await uploadPhotos(panel,"Choose salon cover");
  await uploadPhotos(panel,"Salon gallery",2);
  const order=panel.waitForResponse(r=>r.url().endsWith("/media/order")&&r.status()===204);
  await panel.getByRole("button",{name:"Move photo 2 earlier"}).click();
  await order;
  await panel.setViewportSize({width:360,height:850});
  await panel.reload();
  await panel.getByText(/Manage photos · Papermind/).click();
  await replacePhoto(panel,"Choose salon cover",owner,"COVER",id);
  await replacePhoto(panel,"Salon gallery",owner,"GALLERY",id);
  await panel.reload();
  await panel.getByText(/Manage photos · Papermind/).click();
  await deletePhoto(panel,"Choose salon cover",1);
  await deletePhoto(panel,"Salon gallery",2);
  await panel.setViewportSize({width:430,height:850});
  await panel.goto(origin+"/owner/services");
  await panel.getByText(/Manage image · Signature cut/).click();
  await uploadPhotos(panel,"Service image");
  await replacePhoto(panel,"Service image",owner,"SERVICE",item.id);
  await panel.reload();
  await panel.getByText(/Manage image · Signature cut/).click();
  await panel.getByRole("region",{name:"Service image"}).getByRole("button",{name:"Delete"}).waitFor();
  await deletePhoto(panel,"Service image",1);
  console.log("Verified 360 gallery replacement, 430 service image persistence");
  await panel.goto(origin+"/owner/dashboard");
  await panel.locator("summary").filter({hasText:"Booking rules"}).first().click();
  await panel.locator("input[name=minAdvanceMinutes]").fill("25");
  await panel.getByLabel(/I reviewed/).check();
  await button(panel,"Save rules").click();
  await panel.getByText(/Booking rules saved/).waitFor();
  assert.equal((await owner(root+"/policies")).minAdvanceMinutes,25);
  await panel.goto(origin+"/owner/settings");
  await panel.getByRole("tab",{name:"Booking rules"}).click();
  const notice=panel.locator('form input[type="number"]').nth(1);
  assert.equal(await notice.inputValue(),"25");
  await notice.fill("20");
  const rulesSaved=panel.waitForResponse(r=>r.url().endsWith("/policies")&&r.request().method()==="PUT"&&r.status()===200);
  await button(panel,"Save settings").click();
  await rulesSaved;
  const effective=await owner(root+"/policies");
  assert.equal(effective.minAdvanceMinutes,20);
  assert.equal(effective.revision,2);
  console.log("Verified both booking policy editors with reload and revisions");
  if (process.env.RC_LEGACY_DIST) {
    const old = await login("owner",1366,true);
    await old.locator("summary").filter({hasText:"Booking rules"}).first().click();
    await old.locator("input[name=notice]").fill("35");
    const retired=old.waitForResponse(r=>r.url().endsWith("/visits/rules/"+id));
    await button(old,"Save rules").click();
    const code=(await retired).status();
    assert.ok([400,404,405].includes(code),"retired write status "+code);
    assert.equal((await owner(root+"/policies")).revision,2);
    console.log("Legacy dashboard loaded, old rules rejected",code);
    await old.close();
  }
  const staff = await account("staff");
  const invitation = await owner(root + "/invitations", "POST", {
    name: "Second Barber",
    email: address("staff"),
  });
  let invitationOtp;
  for (let attempt = 0; attempt < 100 && !invitationOtp; attempt++) {
    invitationOtp = mail("staff").match(/Invitation code: (\d{6})/)?.[1];
    if (!invitationOtp) await new Promise(resolve => setTimeout(resolve, 250));
  }
  assert.match(invitationOtp || "", /^\d{6}$/, "Invitation OTP email was not captured");
  await staff("/staff/invitations/accept", "POST", {
    displayName: "Second Barber",
    invitation: invitation.id,
    otp: invitationOtp,
  });
  const second = (await owner(root + "/staff")).find((s) => s.id !== self.id);
  const profile = {
    displayName: "Second Barber",
    level: "SENIOR",
    self: false,
    bookable: true,
  };
  await owner(root + "/staff/" + second.id, "PATCH", {
    ...profile,
    version: second.version,
  });
  await owner(link(second.id), "PUT", { active: true });
  const week = await owner(schedule(second.id));
  await owner(schedule(second.id), "PUT", {
    version: week.version,
    windows: (await owner(schedule(self.id))).windows,
  });
  assert.equal((await report()).options.offers.length, 2);
  const other = await owner(root + "/services", "POST", {
    ...service,
    name: "Unassigned trim",
  });
  await owner("/visits/policy/" + id + "/true", "POST", {});
  const staffPage=await login("staff",1366);
  await staffPage.getByText("Manage barber photos",{exact:true}).click();
  await uploadPhotos(staffPage,"Barber profile photo");
  await uploadPhotos(staffPage,"Barber portfolio",2);
  await staffPage.setViewportSize({width:390,height:850});
  await staffPage.reload();
  await staffPage.getByText("Manage barber photos",{exact:true}).click();
  await replacePhoto(staffPage,"Barber profile photo",staff,"BARBER",second.id);
  await replacePhoto(staffPage,"Barber portfolio",staff,"PORTFOLIO",second.id);
  await staffPage.reload();
  await staffPage.getByText("Manage barber photos",{exact:true}).click();
  await deletePhoto(staffPage,"Barber profile photo",1);
  await deletePhoto(staffPage,"Barber portfolio",2);
  if (process.env.GG_ROLE_SWEEP !== "true") await staffPage.close();
  const customer = await account("customer");
  await customer("/visits/readiness/" + id + "/details", "GET", undefined, 403);
  await staff(root + "/staff", "GET", undefined, 403);
  const date = process.env.TEST_DATE;
  const slots = () =>
    customer("/visits/slots", "POST", {
      pick: {
        shop: id,
        mode: "SPECIFIC",
        chair: 0,
        staff: second.id,
        services: [item.id],
      },
      date,
    });
  const disable = async (active) => {
    const current = await owner(root + "/staff/" + second.id);
    await owner(root + "/staff/" + second.id, "PATCH", {
      ...profile,
      bookable: active,
      version: current.version,
    });
  };

  await outsider("/visits/readiness/" + id + "/details", "GET", undefined, 403);
  await outsider(link(second.id), "PUT", { version: 0, active: false }, 403);
  // Use synthetic bytes and mocked storage. The real decoder admits at most one at a time.
  const grants = await Promise.all([1, 2].map(() => owner("/media", "POST", {
    kind: "GALLERY", shop: id, target: id, bytes: fixture.buffer.length, format: "png",
  })));
  const uploads = grants.map((grant) =>
    owner("/media/" + grant.id + "/finish", "POST", fixture.buffer, [200, 503]));
  const slotStart = Date.now();
  const available = await slots();
  const elapsed = Date.now() - slotStart;
  const statuses = await Promise.all(uploads);
  assert.ok(statuses.includes(200));
  console.log("Concurrent photo finishes", statuses, "slot search ms", elapsed);
  const [quote] = available;
  assert.ok(quote);
  assert.equal(quote.pick.start, date + "T03:30:00Z");
  assert.equal(quote.completion, date + "T04:00:00Z");
  assert.equal(quote.release, date + "T04:05:00Z");
  assert.equal(available.at(-1).pick.start, date + "T11:45:00Z");
  assert.equal(available.length, 34);
  await disable(false);
  assert.equal((await report()).options.offers.length, 1);
  assert.equal((await slots()).length, 0);
  await customer(
    "/visits",
    "POST",
    {
      id: require("node:crypto").randomUUID(),
      pick: quote.pick,
      price: quote.price,
      release: quote.release,
      instant: true,
      notes: "",
      token: quote.token,
      additional: quote.additional,
    },
    409,
  );
  await disable(true);
  assert.ok((await slots()).length);
  const page = await login("customer", 390);
  await page.goto(origin + "/shops");
  await page.getByText("Papermind Test", { exact: true }).first().click();
  await page.getByText(/Unavailable · No bookable barber/).waitFor();
  await page.getByText("Choose this service", { exact: true }).click();
  await page.getByText("Unassigned trim", { exact: true }).waitFor();
  await page.getByLabel("Barber preference").selectOption("staff-" + second.id);
  await button(page, "Find available times").click();
  await page.getByLabel("Date in India").fill(date);
  await button(page, "Find times").click();
  const firstSlot = page.getByRole("button", { name: /IST.*₹/ }).first();
  const browserZone = await page.evaluate(
    () => Intl.DateTimeFormat().resolvedOptions().timeZone,
  );
  assert.equal(
    browserZone.replace("Asia/Calcutta", "Asia/Kolkata"),
    timezoneId,
  );
  assert.match(await firstSlot.innerText(), /9:00.*IST/i);
  await firstSlot.click();
  await fits(page);
  await button(page, "Hold & continue").click();
  await page.waitForURL("**/account/bookings");
  const booked = (await customer("/visits?owner=false")).rows;
  assert.equal(booked.length, 1);
  assert.equal(booked[0].state, "CONFIRMED");
  assert.equal(booked[0].token, 0);
  assert.equal(await page.getByRole("button", { name: /^Pay ₹/ }).count(), 0);
  await page
    .getByText(/Papermind Test.*Confirmed/)
    .first()
    .waitFor();
  assert.match(await page.locator("body").innerText(), /9:00.*IST.*9:30.*IST/i);
  console.log(
    "Browser zone",
    timezoneId,
    "09:00 IST = 03:30 UTC, 34 slots, finish 09:30 IST",
  );
  for (const [api, audience] of [
    [owner, "OWNER"],
    [staff, "STAFF"],
    [customer, "CUSTOMER"],
  ]) {
    const events = (await api("/notifications")).rows;
    assert.ok(
      events.some(
        (e) =>
          e.event === "CONFIRMED" &&
          e.audience === audience &&
          e.message.includes(
            new Date(date + "T03:30:00Z")
              .toLocaleDateString("en-GB", {
                timeZone: "Asia/Kolkata",
                day: "2-digit",
                month: "short",
                year: "numeric",
              })
              .replace("Sept", "Sep") + " 09:00 IST",
          ),
      ),
      audience,
    );
  }
  console.log(
    "Verified second barber, zero-fee customer checkout and three inboxes",
  );
  await panel.goto(origin+"/owner/holidays");
  const change=async(method,label,expected)=>{
    const response=panel.waitForResponse(r=>r.url().includes("/holidays")&&r.request().method()===method);
    await button(panel,label).click();
    assert.equal((await response).status(),expected);
  };
  const fillClosure=async day=>{
    for(const field of ["startDate","endDate"]) await panel.locator("[name="+field+"]").fill(day);
    await panel.locator("form:has([name=startDate]) [name=reason]").fill("Fixture closure");
  };
  await fillClosure("2099-04-02");
  await change("POST","Add holiday",201);
  await button(panel,"Edit holiday").click();
  await panel.locator("form:has([name=startDate]) [name=reason]").fill("Revised closure");
  await change("PATCH","Update holiday",200);
  await panel.getByText(/Revised closure/).first().waitFor();
  const [holiday]=await owner(root+"/holidays");
  assert.equal(holiday.reason,"Revised closure");
  const uri=root+"/holidays/"+holiday.id;
  for(const [method,url,payload] of [["GET",root+"/holidays"],["POST",root+"/holidays",holiday],["PATCH",uri,holiday],["DELETE",uri+"?revision="+encodeURIComponent(holiday.revision)]]) {
    const denied=await outsider(url,method,payload,[403,404]);
    assert.ok([403,404].includes(denied));
  }
  panel.once("dialog",d=>d.accept());
  await change("DELETE","Remove holiday",204);
  await panel.getByText("No salon closures configured.").waitFor();
  await fillClosure(date);
  await change("POST","Add holiday",409);
  assert.equal((await owner(root+"/holidays")).length,0);
  const policy=await owner(root+"/policies");
  const { legacy: _legacy, ...rules } = policy;
  await owner(root+"/policies","PUT",{...rules,lateGraceMinutes:15},400);
  await owner(root+"/policies","PUT",{...rules,reconcile:true,lateGraceMinutes:15},409);
  assert.equal((await owner(root+"/policies")).revision,policy.revision);
  console.log("Verified holiday UI lifecycle, tenant denial and protected appointment");
  const visit=(await owner("/visits?owner=true")).rows.find(v=>v.state==="CONFIRMED");
  await panel.clock.setFixedTime(new Date(visit.starts));
  await panel.goto(origin+"/owner/calendar");
  const deniedCheck=panel.waitForResponse(r=>r.url().endsWith("/checkin"));
  await button(panel,"Check in").click();
  assert.equal((await deniedCheck).status(),409);
  assert.equal((await owner("/visits?owner=true&visit="+visit.id)).rows[0].state,"CONFIRMED");
  if (process.env.GG_ROLE_SWEEP !== "true") await panel.close();
  console.log("Verified fast client clock cannot bypass server check-in");
  const current = await owner(root + "/staff/" + second.id);
  await owner(
    root + "/staff/" + second.id,
    "PATCH",
    { ...profile, version: current.version, bookable: false },
    409,
  );
  await owner(link(second.id), "PUT", { version: 0, active: false }, 409);
  await owner(
    root + "/chairs/" + seat.id,
    "PATCH",
    { ...chair, status: "INACTIVE", version: seat.version },
    409,
  );
  await owner(
    root + "/services/" + item.id,
    "PATCH",
    { ...service, status: "INACTIVE", version: item.version },
    409,
  );
  await owner(
    root + "/holidays",
    "POST",
    { startDate: date, endDate: date, closed: true, reason: "Closed" },
    409,
  );
  await owner(
    root + "/business-hours",
    "PUT",
    { days: hours.days.map((d) => ({ ...d, closed: true, intervals: [] })) },
    409,
  );
  const after = await owner(schedule(second.id));
  await owner(
    schedule(second.id),
    "PUT",
    { version: after.version, windows: [] },
    422,
  );
  assert.ok((await report()).ready);
  assert.equal((await report()).options.unavailable[0].service, other.id);
  await page.goto(origin+"/account/profile");
  await uploadPhotos(page,"Profile photo");
  await replacePhoto(page,"Profile photo",customer,"AVATAR",(await customer("/users/me")).id);
  await page.reload();
  await deletePhoto(page,"Profile photo",1);
  console.log("Verified mobile reload and deletion for six media types including portfolio replacement");
  if (process.env.GG_ROLE_SWEEP !== "true") await page.close();
  const lookup=await admin("/users/lookup?prefix=another");
  const user=lookup.rows.find(x=>x.email===address("another"));
  assert.ok(user);
  await outsider("/users/lookup?prefix=another","GET",undefined,403);
  const sessions=await outsider("/users/me/sessions");
  const activeSession=sessions.find(x=>x.current);
  assert.ok(activeSession);
  await outsider("/users/me/sessions/"+activeSession.id,"DELETE",undefined,204);
  await outsider("/users/me/sessions","GET",undefined,[401,403]);
  await admin("/users/"+user.id+"/status","PATCH",{status:"SUSPENDED",reason:"Local regression check"},204);
  await outsider("/users/me","GET",undefined,[401,403]);
  await admin("/users/"+user.id+"/status","PATCH",{status:"ACTIVE",reason:"Local regression complete"},204);
  console.log("Verified restricted account lookup, status changes and session revocation");
  if (process.env.GG_ROLE_SWEEP === "true") {
    await require("./role-sweep.cjs")({ login, origin, owner, staff, customer, id, second, visit, date, sessions: {staff:staffPage, owner:panel, customer:page} });
  }
  console.log("Verified mobile owner gallery, cover, reorder, desktop staff profile and portfolio, private customer avatar");
  console.log("Verified reserved resource and calendar protections");
};
