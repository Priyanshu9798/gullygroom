const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const crypto = require("node:crypto");

function totp(secret) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  let bits = 0, value = 0;
  const bytes = [];
  for (const letter of secret.replace(/=+$/, "")) {
    value = (value << 5) | alphabet.indexOf(letter);
    bits += 5;
    if (bits >= 8) { bits -= 8; bytes.push((value >>> bits) & 255); }
  }
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30000)));
  const digest = crypto.createHmac("sha1", Buffer.from(bytes)).update(counter).digest();
  const offset = digest[digest.length - 1] & 15;
  return String((digest.readUInt32BE(offset) & 0x7fffffff) % 1000000).padStart(6, "0");
}

module.exports = async (browser, origin, visit) => {
  const fresh=!!process.env.TEST_MAILBOX;
  const barberName=fresh?"Second Barber":"Example stylist 1";
  async function login(role,width) {
    const p=await browser.newPage({viewport:{width,height:850}});
    p.setDefaultTimeout(12000);
    const appOrigin=role==="admin"?(process.env.TEST_ADMIN_ORIGIN||origin):origin;
    await p.route("**/*",route=>route.request().url().startsWith(appOrigin+"/")?route.continue():route.abort());
    await p.goto(appOrigin+"/login");
    await p.getByLabel("Email address",{exact:true}).fill((fresh?role:"gg05-"+role+"1")+"@example.invalid");
    await p.getByLabel("Password",{exact:true}).fill(process.env.TEST_LOGIN);
    const response=p.waitForResponse(r=>r.request().method()==="POST" && r.url().endsWith("/auth/login"));
    await p.getByRole("button",{name:"Sign in",exact:true}).click();
    const loginResponse=await response;
    if(loginResponse.status()!==200) console.log("Login failure",role,loginResponse.status(),(await loginResponse.text()).slice(0,500));
    assert.equal(loginResponse.status(),200,"Review journey login for "+role);
    if (role === "admin") {
      const [enrollment] = await Promise.all([
        p.waitForResponse(r=>r.url().endsWith("/admin/mfa/enroll") && r.request().method()==="POST"),
        p.getByRole("button",{name:"Set up Authenticator App"}).click()
      ]);
      assert.equal(enrollment.status(),200);
      await p.getByLabel("6-digit authenticator code").fill(totp((await enrollment.json()).secret));
      const [confirmed] = await Promise.all([
        p.waitForResponse(r=>r.url().endsWith("/admin/mfa/enroll/confirm") && r.request().method()==="POST"),
        p.getByRole("button",{name:"Confirm & Enable MFA"}).click()
      ]);
      assert.equal(confirmed.status(),200,"Admin MFA confirmation status");
      await p.getByRole("button",{name:/I have saved these codes/}).click();
      await p.getByText("Review moderation",{exact:true}).waitFor();
    }
    await p.waitForURL(role==="customer"?"**/account/bookings":"**/"+role+"/dashboard");
    fs.mkdirSync(path.resolve("target/phase07-browser"),{recursive:true});
    await p.screenshot({path:path.resolve("target/phase07-browser/"+role+"-dashboard-"+width+".png"),fullPage:true});
    return p;
  }
  const click=(p,name)=>p.getByRole("button",{name,exact:true}).first().click();
  const navigate=(p,path)=>p.goto(origin+path);
  const action=async(p,name,part)=>{
    console.log("Review journey",name);
    const [response]=await Promise.all([p.waitForResponse(r=>r.url().includes(part) && r.request().method()!=="GET"),click(p,name)]);
    assert(response.ok(),name+" status "+response.status());
  };
  const barber=await login("staff",390);
  await navigate(barber,"/staff/bookings/"+visit);
  await click(barber,"Service confirmation and ratings");


  const buyer=await login("customer",390);
  await navigate(buyer,"/account/bookings/"+visit);
  await click(buyer,"Service confirmation and ratings");
  await action(buyer,"I personally received this service","/confirm/RECEIVED");
  for(const subject of ["Salon","Barber"]){
    await buyer.getByLabel(subject+" stars").selectOption("5");
    await buyer.getByLabel(subject+" comments",{exact:false}).fill(subject+" verified experience");
    await action(buyer,"Publish "+subject.toLowerCase()+" rating","/"+subject.toUpperCase());
    await buyer.getByText("Update "+subject.toLowerCase()+" rating",{exact:true}).waitFor();
  }
  assert(await buyer.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
  await buyer.getByText("Book again",{exact:true}).first().click();
  await buyer.getByText(/I confirm this new selection/).waitFor();
  assert.equal(await buyer.getByLabel("Barber preference").inputValue().then(v=>v.startsWith("staff-")),true);
  await buyer.getByLabel(/I confirm this new selection/).check();
  await buyer.getByRole("button",{name:"Find available times"}).click();
  assert.equal(await buyer.getByLabel("Date in India").inputValue(),"");
  const salonPath="/shops/"+new URL(buyer.url()).pathname.split("/")[2];
  await buyer.getByLabel("Date in India").fill(process.env.TEST_DATE);
  await action(buyer,"Find times","/visits/slots");
  await buyer.getByRole("button",{name:/IST.*\u20b9/}).first().click();
  await buyer.getByRole("button",{name:"Hold & continue"}).waitFor();
  await navigate(buyer,"/account/notifications");
  const consent=buyer.getByLabel("Review a verified visit");
  assert.equal(await consent.isChecked(),false);
  for(const enabled of [true,false]){
    const [saved]=await Promise.all([buyer.waitForResponse(r=>r.url().endsWith("/optional/REVIEW/"+enabled)),consent.click()]);
    assert(saved.ok());
    await buyer.waitForFunction(value=>[...document.querySelectorAll("label")].find(l=>l.textContent.includes("Review a verified visit"))?.querySelector("input")?.checked===value,enabled);
  }
  await navigate(buyer,salonPath);
  await buyer.getByText("Salon verified experience",{exact:true}).waitFor();
  const [savedSalon]=await Promise.all([
    buyer.waitForResponse(r=>r.url().includes("/favourites/") && r.request().method()==="PUT"),
    buyer.locator(".salon-detail-actions").getByRole("button",{name:/^Save /}).click()
  ]);
  assert(savedSalon.ok());
  const profile=buyer.getByText(barberName,{exact:true}).first().locator("..");
  const [savedBarber]=await Promise.all([
    buyer.waitForResponse(r=>r.url().includes("/favourites/") && r.request().method()==="PUT"),
    profile.getByRole("button",{name:"Save barber"}).click()
  ]);
  assert(savedBarber.ok());
  await navigate(buyer,"/account/favorites");
  await buyer.getByText(barberName+" at").waitFor();
  await buyer.reload();
  await buyer.getByText(barberName+" at").waitFor();
  const publicReview=async()=>{
    await navigate(buyer,salonPath);
    await buyer.getByText(/5 from 1 reviews/).waitFor();
  };
  await publicReview();
  console.log("Verified published reviews before barber confirmation");
  await action(barber,"I personally performed this service","/confirm/PERFORMED");
  await profile.getByText("Barber reviews",{exact:true}).click();
  await buyer.getByText("Barber verified experience",{exact:true}).waitFor();
  if(fresh) {
    await buyer.close();
    await barber.close();
    console.log("Phase 06 verified fresh registration to dual rating, saved items and repeat quote");
    return;
  }
  await navigate(barber,"/staff/dashboard");
  await barber.getByText("My barber reputation",{exact:true}).first().click();
  await barber.getByText("5/5 Barber verified experience",{exact:true}).waitFor();
  await barber.close();
  const owner=await login("owner",1366);
  await navigate(owner,"/owner/reviews");
  const review=owner.locator("article").filter({hasText:"Salon verified experience"});
  await review.getByLabel("Salon reply").fill("Thank you");
  await review.getByText("Save reply",{exact:true}).click();
  await review.getByText("Delete reply",{exact:true}).waitFor();
  await navigate(owner,salonPath);
  await owner.getByText("Salon reply: Thank you",{exact:true}).waitFor();
  await navigate(buyer,"/account/bookings/"+visit);
  await click(buyer,"Service confirmation and ratings");
  await buyer.getByLabel("Salon comments",{exact:false}).fill("Updated salon experience");
  await action(buyer,"Update salon rating","/reviews/");
  await owner.reload();
  await owner.getByText("Updated salon experience",{exact:true}).waitFor();
  await owner.getByText(/edited/).first().waitFor();
  await owner.getByText("Salon reply: Thank you",{exact:true}).waitFor();
  await owner.getByText("Report review",{exact:true}).click();
  await owner.getByLabel("Report category").selectOption("OTHER");
  await action(owner,"Submit report","/reports/");
  await publicReview();
  await navigate(owner,"/owner/dashboard");
  await owner.getByText("Example Studio 1 reputation",{exact:true}).first().click();
  await owner.getByLabel("Period",{exact:false}).first().selectOption("7");
  await owner.getByText(/salon reviews awaiting a reply/).first().waitFor();
  await owner.close();
  const admin=await login("admin",1366);
  await admin.getByText("Review moderation",{exact:true}).click();
  await admin.getByLabel("Decision reason").first().selectOption("OTHER");
  await action(admin,"HIDE","/decision");
  await admin.getByText("RESTORE",{exact:true}).first().waitFor();
  await navigate(buyer,salonPath);
  await buyer.getByText("No verified reviews yet.",{exact:true}).first().waitFor();
  await navigate(buyer,"/account/bookings/"+visit);
  await click(buyer,"Service confirmation and ratings");
  await buyer.getByLabel(/Explain your appeal/).fill("Please reconsider this rating");
  await action(buyer,"Submit appeal","/appeal");
  await admin.reload();
  await admin.getByText("Review moderation",{exact:true}).click();
  await admin.getByLabel("Decision reason").first().selectOption("VERIFIED");
  await action(admin,"ACCEPT APPEAL","/decision");
  await admin.getByText("RESTORE",{exact:true}).first().waitFor();
  await admin.getByLabel("Decision reason").first().selectOption("VERIFIED");
  await action(admin,"RESTORE","/decision");
  await publicReview();
  await admin.setViewportSize({width:390,height:850});
  await admin.getByText("Restrict eligibility for confirmed fraud",{exact:true}).click();
  await admin.getByLabel("Visit UUID",{exact:true}).fill(visit);
  const caseId=require("node:crypto").randomUUID();
  await admin.getByLabel("Independent case UUID").fill(caseId);
  await admin.getByLabel(/I verified independent/).check();
  await action(admin,"Restrict this visit","/restrict");
  await navigate(buyer,salonPath);
  await buyer.getByText("No verified reviews yet.",{exact:true}).first().waitFor();
  await admin.getByText("Correct a fraud restriction",{exact:true}).click();
  await admin.getByLabel("Restricted visit UUID").fill(visit);
  await admin.getByText(new RegExp(caseId)).waitFor();
  await admin.getByLabel("Correction reason").selectOption("WRONG_VISIT");
  await action(admin,"Reverse restriction","/reverse");
  await publicReview();
  console.log("Verified fraud restriction and recovery");
  if (process.env.GG_ROLE_SWEEP === "true")
    await require("./route-sweep.cjs")(admin, process.env.TEST_ADMIN_ORIGIN || origin, "admin", [
      "/admin/dashboard", "/admin/approvals", "/admin/shops", "/admin/users",
      "/admin/operations", "/admin/finance", "/admin/campaigns",
    ]);
  await buyer.close();
  await admin.close();
  console.log("Phase 06 browser verified staff, customer, owner, admin");
};
