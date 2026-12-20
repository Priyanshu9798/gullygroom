const assert = require("node:assert/strict");

module.exports = async (browser, origin, visit) => {
  async function login(role,width) {
    const p=await browser.newPage({viewport:{width,height:850}});
    p.setDefaultTimeout(12000);
    await p.route("**/*",route=>route.request().url().startsWith(origin+"/")?route.continue():route.abort());
    await p.goto(origin+"/login");
    await p.locator("input[type=email]").fill("gg05-"+role+"1@example.invalid");
    await p.locator("input[type=password]").fill(process.env.TEST_LOGIN);
    await p.locator("button[type=submit]").first().click();
    await p.waitForURL(role==="customer"?"**/account/bookings":"**/"+role+"/dashboard");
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
  await action(barber,"I personally performed this service","/confirm/PERFORMED");
  await barber.close();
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
  assert.equal(await buyer.getByLabel("Date in India").inputValue(),"");
  assert.equal(await buyer.getByLabel("Barber preference").inputValue().then(v=>v.startsWith("staff-")),true);
  await navigate(buyer,"/account/notifications");
  const consent=buyer.getByLabel("Review a verified visit");
  assert.equal(await consent.isChecked(),false);
  for(const enabled of [true,false]){
    const [saved]=await Promise.all([buyer.waitForResponse(r=>r.url().endsWith("/optional/REVIEW/"+enabled)),consent.click()]);
    assert(saved.ok());
    await buyer.waitForFunction(value=>[...document.querySelectorAll("label")].find(l=>l.textContent.includes("Review a verified visit"))?.querySelector("input")?.checked===value,enabled);
  }
  await navigate(buyer,"/shops/gg05-demo-1");
  await buyer.getByText("Salon verified experience",{exact:true}).waitFor();
  await action(buyer,"Save salon","/favourites/");
  await action(buyer,"Save barber","/favourites/");
  await navigate(buyer,"/account/favorites");
  await buyer.getByText(/Example stylist 1 at/).waitFor();
  await buyer.reload();
  await buyer.getByText(/Example stylist 1 at/).waitFor();
  await buyer.close();
  const owner=await login("owner",1366);
  await navigate(owner,"/owner/reviews");
  const review=owner.locator("article").filter({hasText:"Salon verified experience"});
  await review.getByLabel("Salon reply").fill("Thank you");
  await review.getByText("Save reply",{exact:true}).click();
  await review.getByText("Delete reply",{exact:true}).waitFor();
  await navigate(owner,"/shops/gg05-demo-1");
  await owner.getByText("Report review",{exact:true}).click();
  await owner.getByLabel("Report category").selectOption("OTHER");
  await action(owner,"Submit report","/reports/");
  await owner.close();
  const admin=await login("admin",1366);
  await admin.getByText("Review moderation",{exact:true}).click();
  await admin.getByLabel("Decision reason").first().selectOption("OTHER");
  await action(admin,"HIDE","/decision");
  await admin.getByText("RESTORE",{exact:true}).first().waitFor();
  await admin.close();
  console.log("Phase 06 browser verified staff, customer, owner, admin");
};
