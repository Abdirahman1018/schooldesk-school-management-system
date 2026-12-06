let csrfToken = "";
let staff = [];
let currencyCode = "GBP";
const $ = selector => document.querySelector(selector);
const safe = value => String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const today = new Date();
const dateText = date => `${date.getFullYear()}-${String(date.getMonth()+1).padStart(2,"0")}-${String(date.getDate()).padStart(2,"0")}`;
const monthText = date => dateText(date).slice(0,7);
const amountText = value => new Intl.NumberFormat(currencyCode === "GBP" ? "en-GB" : undefined,{style:"currency",currency:currencyCode,minimumFractionDigits:2,maximumFractionDigits:2}).format(Number(value || 0));
function show(selector, text, kind=""){const box=$(selector);box.textContent=text;box.className=`finance-message ${kind}`.trim();}

async function api(path, options={}){
  const headers={...(options.headers||{})};
  if(options.body)headers["Content-Type"]="application/json";
  const method=(options.method||"GET").toUpperCase();
  if(method!=="GET")headers["X-CSRF-TOKEN"]=csrfToken;
  const response=await fetch(path,{...options,headers,credentials:"same-origin"});
  if(response.status===401){location.href="/login.html";throw new Error("Please sign in again.");}
  if(!response.ok){let detail=`Request failed (${response.status}).`;try{const data=await response.json();detail=data.detail||data.message||detail;}catch{}throw new Error(detail);}
  return response.status===204?null:response.json();
}

function setMonthDefaults(){
  const month=monthText(today), date=dateText(today);
  $("#month-filter").value=month;
  $("#charge-form").elements.month.value=month;
  $("#charge-form").elements.dueDate.value=`${month}-10`;
  $("#entry-form").elements.entryDate.value=date;
  $("#payment-form").elements.receivedOn.value=date;
  $("#payroll-form").elements.month.value=month;
  $("#payroll-form").elements.paidOn.value=date;
}

async function loadSummary(month){
  const data=await api(`/api/finance/summary?month=${encodeURIComponent(month)}`);
  [["fees-charged",data.feesCharged],["fees-collected",data.feesCollected],["other-income",data.otherIncome],["expenses",data.expenses],["payroll-paid",data.payrollPaid]].forEach(([id,value])=>document.getElementById(id).textContent=amountText(value));
}
async function loadPlans(){
  const plans=await api("/api/finance/fee-plans");
  $("#fee-plan-rows").innerHTML=plans.map(p=>`<tr><td>${safe(p.grade)}</td><td>${safe(p.className||"All classes")}</td><td>${amountText(p.monthlyAmount)}</td><td>${p.active?"Active":"Inactive"}</td></tr>`).join("")||'<tr><td colspan="4">No fee plans set yet.</td></tr>';
}
async function loadCharges(month){
  const charges=await api(`/api/finance/charges?month=${encodeURIComponent(month)}`);
  $("#charge-rows").innerHTML=charges.map(c=>`<tr><td>${safe(c.studentName)}<br><small>${safe(c.studentId)}</small></td><td>${safe(c.grade)} / ${safe(c.className||"—")}</td><td>${amountText(c.amountDue)}</td><td>${amountText(c.amountPaid)}</td><td>${amountText(c.balance)}</td><td>${Number(c.balance)>0?`<button class="row-action" data-charge="${c.chargeId}" data-balance="${Number(c.balance)}">Record payment</button>`:"Paid"}</td></tr>`).join("")||'<tr><td colspan="6">No monthly charges. Add a fee plan, then generate charges.</td></tr>';
  const outstanding=charges.filter(c=>Number(c.balance)>0);
  $("#payment-form").elements.chargeId.innerHTML='<option value="">Choose student fee</option>'+outstanding.map(c=>`<option value="${c.chargeId}" data-balance="${Number(c.balance)}">${safe(c.studentName)} · ${safe(c.studentId)} · balance ${amountText(c.balance)}</option>`).join("");
  $("#payment-form").elements.amount.value="";
}
async function loadEntries(month){
  const rows=await api(`/api/finance/entries?month=${encodeURIComponent(month)}`);
  $("#entry-rows").innerHTML=rows.map(e=>`<tr><td>${safe(e.entryDate)}</td><td>${safe(e.entryType)}</td><td>${safe(e.category)}</td><td>${amountText(e.amount)}</td><td>${safe(e.paymentMethod)}</td><td>${safe(e.recordedBy)}</td></tr>`).join("")||'<tr><td colspan="6">No entries for this month.</td></tr>';
}
async function loadPayments(month){
  const rows=await api(`/api/finance/payments?month=${encodeURIComponent(month)}`);
  $("#payment-rows").innerHTML=rows.map(p=>`<tr><td>${safe(p.receivedOn)}</td><td>${safe(p.studentName)}<br><small>${safe(p.studentId)}</small></td><td>${amountText(p.amount)}</td><td>${safe(p.paymentMethod)}</td><td>${safe(p.reference||"—")}</td></tr>`).join("")||'<tr><td colspan="5">No payments received this month.</td></tr>';
}
async function loadStaff(){
  staff=await api("/api/finance/staff");
  $("#staff-rows").innerHTML=staff.map(p=>`<tr><td>${safe(p.displayName)}<br><small>${safe(p.username)}</small></td><td>${safe(p.role)}</td><td>${safe(p.employeeCode||"—")}</td><td>${safe(p.jobTitle||"—")}</td><td><input type="number" min="0" step="0.01" value="${p.monthlySalary??""}" data-salary="${safe(p.username)}" aria-label="Monthly salary for ${safe(p.displayName)}"></td><td><button class="row-action" data-save-salary="${safe(p.username)}">Save salary</button></td></tr>`).join("")||'<tr><td colspan="6">No enabled staff accounts.</td></tr>';
  $("#payroll-form").elements.username.innerHTML='<option value="">Choose staff member</option>'+staff.map(p=>`<option value="${safe(p.username)}">${safe(p.displayName)} — ${safe(p.role)}</option>`).join("");
}
async function loadPayroll(month){
  const rows=await api(`/api/finance/payroll?month=${encodeURIComponent(month)}`);
  $("#payroll-rows").innerHTML=rows.map(p=>`<tr><td>${safe(p.displayName)}</td><td>${safe(String(p.payMonth).slice(0,7))}</td><td>${amountText(p.amount)}</td><td>${safe(p.paidOn)}</td><td>${safe(p.paymentMethod)}</td><td>${safe(p.reference||"—")}</td></tr>`).join("")||'<tr><td colspan="6">No payroll payments recorded for this month.</td></tr>';
}
async function refresh(){
  const month=$("#month-filter").value;
  if(!month)return;
  try{await Promise.all([loadSummary(month),loadPlans(),loadCharges(month),loadPayments(month),loadEntries(month),loadStaff(),loadPayroll(month)]);show("#page-message","");}
  catch(error){show("#page-message",error.message,"error");}
}

$("#fee-plan-form").addEventListener("submit",async event=>{
  event.preventDefault();const form=event.currentTarget;const data=Object.fromEntries(new FormData(form));data.monthlyAmount=Number(data.monthlyAmount);
  try{await api("/api/finance/fee-plans",{method:"POST",body:JSON.stringify(data)});form.reset();show("#plan-message","Monthly fee plan saved.","success");await loadPlans();}
  catch(error){show("#plan-message",error.message,"error");}
});
$("#charge-form").addEventListener("submit",async event=>{
  event.preventDefault();const data=Object.fromEntries(new FormData(event.currentTarget));
  if(!confirm(`Generate monthly fee charges for ${data.month}? Existing charges will not be duplicated.`))return;
  try{const result=await api("/api/finance/charges/generate",{method:"POST",body:JSON.stringify(data)});show("#charge-message",`${result.created} new charges created for ${result.month}.`,"success");$("#month-filter").value=data.month;await refresh();}
  catch(error){show("#charge-message",error.message,"error");}
});
$("#charge-rows").addEventListener("click",event=>{
  const button=event.target.closest("[data-charge]");if(!button)return;
  const select=$("#payment-form").elements.chargeId;select.value=button.dataset.charge;
  $("#payment-form").elements.amount.value=button.dataset.balance;
  $("#payment-form").scrollIntoView({behavior:"smooth",block:"center"});
});
$("#payment-form").elements.chargeId.addEventListener("change",event=>{
  const option=event.target.selectedOptions[0];$("#payment-form").elements.amount.value=option?.dataset.balance||"";
});
$("#payment-form").addEventListener("submit",async event=>{
  event.preventDefault();const data=Object.fromEntries(new FormData(event.currentTarget));data.chargeId=Number(data.chargeId);data.amount=Number(data.amount);
  try{const result=await api("/api/finance/payments",{method:"POST",body:JSON.stringify(data)});show("#payment-message",`Payment saved. Remaining balance: ${amountText(result.remaining)}.`,"success");await refresh();}
  catch(error){show("#payment-message",error.message,"error");}
});
$("#entry-form").addEventListener("submit",async event=>{
  event.preventDefault();const data=Object.fromEntries(new FormData(event.currentTarget));data.amount=Number(data.amount);
  try{await api("/api/finance/entries",{method:"POST",body:JSON.stringify(data)});show("#entry-message","Finance entry saved.","success");event.currentTarget.elements.category.value="";event.currentTarget.elements.amount.value="";event.currentTarget.elements.reference.value="";event.currentTarget.elements.note.value="";await refresh();}
  catch(error){show("#entry-message",error.message,"error");}
});
$("#staff-rows").addEventListener("click",async event=>{
  const button=event.target.closest("[data-save-salary]");if(!button)return;
  const username=button.dataset.saveSalary;const input=[...$("#staff-rows").querySelectorAll("input[data-salary]")].find(item=>item.dataset.salary===username);if(!input||input.value==="")return show("#payroll-message","Enter a salary amount, or enter 0 if no fixed salary is set.","error");
  try{await api(`/api/finance/staff/${encodeURIComponent(username)}/salary`,{method:"PATCH",body:JSON.stringify({monthlySalary:Number(input.value)})});show("#payroll-message","Staff salary saved.","success");await loadStaff();}
  catch(error){show("#payroll-message",error.message,"error");}
});
$("#payroll-form").elements.username.addEventListener("change",event=>{
  const person=staff.find(item=>item.username===event.target.value);if(person?.monthlySalary!=null)$("#payroll-form").elements.amount.value=person.monthlySalary;
});
$("#payroll-form").addEventListener("submit",async event=>{
  event.preventDefault();const data=Object.fromEntries(new FormData(event.currentTarget));data.amount=Number(data.amount);
  try{await api("/api/finance/payroll",{method:"POST",body:JSON.stringify(data)});show("#payroll-message","Payroll payment recorded.","success");await refresh();}
  catch(error){show("#payroll-message",error.message,"error");}
});
$("#refresh").addEventListener("click",refresh);
$("#month-filter").addEventListener("change",refresh);

(async()=>{
  setMonthDefaults();
  try{
    const token=await fetch("/api/csrf").then(response=>response.json());csrfToken=token.token;$("#logout-csrf").value=csrfToken;
    const me=await api("/api/me");currencyCode=me.currencyCode||"GBP";$("#currency-code").textContent=currencyCode;$("#school-title").textContent=`${me.schoolName} — fees and school accounts`;
    const roles=me.roles;
    document.querySelectorAll("[data-admin-only]").forEach(link=>link.hidden=!roles.includes("ADMIN"));
    await refresh();
  }catch(error){show("#page-message",error.message,"error");}
})();
