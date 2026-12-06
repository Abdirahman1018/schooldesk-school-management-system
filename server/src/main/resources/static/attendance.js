let csrfToken="";
let canMark=false;
let rosterLoaded=false;
let schoolClasses=[];
const attendanceRows=document.querySelector("#attendance-rows");
const statusChoices=[["Present","Present"],["Absent","Absent"],["Late","Late"],["Excused","Excused"]];
const escapeHtml=value=>String(value??"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
function notice(text,warning=false){const element=document.querySelector("#attendance-message");element.textContent=text;element.classList.toggle("warning",warning);}
async function api(path,options={}){
  const headers={...(options.headers||{})};if(options.body){headers["Content-Type"]="application/json";headers["X-CSRF-TOKEN"]=csrfToken;}
  const response=await fetch(path,{...options,headers,credentials:"same-origin"});
  if(response.status===401){location.href="/login.html";throw new Error("Please sign in again.");}
  if(!response.ok){let message=`Request failed (${response.status}).`;try{const body=await response.json();message=body.detail||body.message||message;}catch{}throw new Error(message);}
  return response.status===204?null:response.json();
}
function updateSummary(){
  const statuses=[...attendanceRows.querySelectorAll("select")].map(select=>select.value);
  const count=status=>statuses.filter(value=>value===status).length;
  document.querySelector("#attendance-summary").textContent=`${statuses.length} students · ${count("Present")} present · ${count("Absent")} absent · ${count("Late")} late · ${count("Excused")} excused · ${count("")} not marked`;
  document.querySelector("#roster-count").textContent=`${statuses.length} enrolled students in this roster`;
  document.querySelector("#save-attendance").disabled=!statuses.some((status,index)=>status!==attendanceRows.querySelectorAll("select")[index].dataset.original);
}
async function loadRoster(){
  const date=document.querySelector("#attendance-date").value,grade=document.querySelector("#attendance-grade").value,className=document.querySelector("#attendance-class").value.trim();
  if(!date||!grade){notice("Choose both a date and a grade first.",true);return;}
  notice("Loading roster…");attendanceRows.innerHTML="";rosterLoaded=false;
  const query=new URLSearchParams({date,grade,className});
  try{
    const roster=await api(`/api/attendance?${query}`);
    if(roster.length>5000){notice("This grade has over 5,000 students. Filter by class before saving attendance.",true);document.querySelector("#roster-count").textContent="More than 5,000 students; choose a class.";return;}
    attendanceRows.innerHTML=roster.map(student=>`<tr><td>${escapeHtml(student.studentId)}</td><td><strong>${escapeHtml(student.studentName)}</strong></td><td>${escapeHtml(student.grade)}</td><td>${escapeHtml(student.className||"—")}</td><td><select data-student="${escapeHtml(student.studentId)}" data-original="${student.attendanceStatus==="UNMARKED"?"":escapeHtml(student.attendanceStatus)}" ${canMark?"":"disabled"}><option value="" ${student.attendanceStatus==="UNMARKED"?"selected":""} ${student.attendanceStatus==="UNMARKED"?"":"disabled"}>Not marked</option>${statusChoices.map(([value,label])=>`<option value="${value}" ${student.attendanceStatus===value?"selected":""}>${label}</option>`).join("")}</select></td></tr>`).join("");
    rosterLoaded=true;notice(roster.length?"Set each student's attendance, then save the changes.":"No enrolled students were found for this grade and class.");updateSummary();
  }catch(error){notice(error.message,true);}
}
function populateClassOptions(){
  const grade=document.querySelector("#attendance-grade").value;
  const select=document.querySelector("#attendance-class");
  const names=[...new Set(schoolClasses.filter(item=>item.active&&item.grade===grade).map(item=>item.className))].sort();
  select.innerHTML='<option value="">All active classes</option>'+names.map(name=>`<option value="${escapeHtml(name)}">${escapeHtml(name)}</option>`).join("");
}
document.querySelector("#load-roster").addEventListener("click",loadRoster);
document.querySelector("#attendance-grade").addEventListener("change",populateClassOptions);
document.querySelector("#attendance-rows").addEventListener("change",updateSummary);
document.querySelector("#mark-present").addEventListener("click",()=>{attendanceRows.querySelectorAll("select").forEach(select=>select.value="Present");updateSummary();});
document.querySelector("#save-attendance").addEventListener("click",async()=>{
  const date=document.querySelector("#attendance-date").value;
  const marks=[...attendanceRows.querySelectorAll("select")].filter(select=>select.value&&select.value!==select.dataset.original).map(select=>({studentId:select.dataset.student,status:select.value}));
  if(!marks.length){notice("There are no attendance changes to save.");return;}
  const button=document.querySelector("#save-attendance");button.disabled=true;notice("Saving attendance…");
  try{const result=await api("/api/attendance",{method:"POST",body:JSON.stringify({date,marks})});notice(`Saved attendance for ${result.saved} students.`);await loadRoster();}
  catch(error){notice(error.message,true);button.disabled=false;}
});
(async()=>{
  const date=new Date();document.querySelector("#attendance-date").value=`${date.getFullYear()}-${String(date.getMonth()+1).padStart(2,"0")}-${String(date.getDate()).padStart(2,"0")}`;
  try{const token=await fetch("/api/csrf").then(response=>response.json());csrfToken=token.token;document.querySelector("#logout-csrf").value=csrfToken;const me=await api("/api/me");schoolClasses=await api("/api/classes");document.querySelector(".attendance-head h1").textContent=`${me.schoolName} attendance`;const grades=[...new Set(schoolClasses.filter(item=>item.active).map(item=>item.grade))].sort((a,b)=>a.localeCompare(b,undefined,{numeric:true}));const gradeSelect=document.querySelector("#attendance-grade");gradeSelect.innerHTML='<option value="">Choose grade</option>'+grades.map(grade=>`<option value="${escapeHtml(grade)}">${escapeHtml(grade)}</option>`).join("");canMark=me.roles.includes("ADMIN")||me.roles.includes("REGISTRAR");document.querySelector("#mark-present").hidden=!canMark;document.querySelector("#save-attendance").hidden=!canMark;if(me.roles.includes("VIEWER")){notice("Your account has view-only access. Ask an administrator for registrar access.");}else if(!grades.length){notice("Create an active class before taking attendance.");}}
  catch(error){notice(error.message,true);}
})();
