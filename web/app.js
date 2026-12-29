(() => {
  "use strict";

  const STORAGE_KEY = "arabsa_exams_web_v1";
  const GRADES = [
    "Grade 1", "Grade 2", "Grade 3", "Grade 4",
    "Grade 5", "Grade 6", "Grade 7", "Grade 8"
  ];
  const SECTIONS = ["A", "B", "C", "D", "All"];
  const OPTIONS = ["A", "B", "C", "D"];

  const SAMPLE_CSV = [
    "Student ID,OMR Roll Number,Full Name,Grade,Section,Gender",
    "ARB-2026-001,1001,Abebe Kebede,Grade 8,A,Male",
    "ARB-2026-002,1002,Bontu Tadesse,Grade 8,A,Female",
    "ARB-2026-003,1003,Chala Bekele,Grade 8,A,Male",
    "ARB-2026-004,1004,Desta Alemu,Grade 8,B,Female",
    "ARB-2026-005,1005,Elias Girma,Grade 7,A,Male"
  ].join("\n");

  const defaultState = () => ({
    school: {
      name: "Arabsa Primary and Middle School",
      academicYear: "2026/27"
    },
    students: [],
    exams: [],
    results: [],
    activity: []
  });

  let state = loadState();
  let pendingCsvValidRows = [];
  let activeKeyExamId = null;
  let activeKeyDraft = [];
  let omrAnswers = {}; // qNum -> "A" | "B" | "C" | "D" | "MULTI" | ""
  let cameraStream = null;

  function loadState() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return defaultState();
      const parsed = JSON.parse(raw);
      return {
        ...defaultState(),
        ...parsed,
        school: { ...defaultState().school, ...(parsed.school || {}) }
      };
    } catch {
      return defaultState();
    }
  }

  function saveState() {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  }

  function logActivity(text) {
    state.activity.unshift({
      id: uid(),
      text,
      time: new Date().toLocaleString()
    });
    state.activity = state.activity.slice(0, 30);
  }

  function uid() {
    return (crypto.randomUUID ? crypto.randomUUID() : String(Date.now() + Math.random()));
  }

  function escapeHtml(val) {
    return String(val ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function safeCsvCell(val) {
    let s = String(val ?? "");
    if (/^[=+\-@\t\r]/.test(s)) s = "'" + s;
    if (/[",\n\r]/.test(s)) s = '"' + s.replace(/"/g, '""') + '"';
    return s;
  }

  function formatNum(n) {
    const num = Number(n || 0);
    return Number.isInteger(num) ? String(num) : num.toFixed(2).replace(/\.?0+$/, "");
  }

  function toast(msg, isError = false) {
    const el = document.getElementById("toast");
    el.textContent = msg;
    el.className = "toast show" + (isError ? " error" : "");
    clearTimeout(toast._t);
    toast._t = setTimeout(() => { el.className = "toast"; }, 3000);
  }

  function openModal(id) {
    document.getElementById(id).classList.add("open");
  }

  function closeModal(id) {
    document.getElementById(id).classList.remove("open");
  }

  function downloadFile(filename, content, mime) {
    const blob = new Blob([content], { type: mime });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  }

  function populateSelectOptions(selectEl, items, includeAllLabel) {
    const prev = selectEl.value;
    selectEl.innerHTML = (includeAllLabel ? `<option value="">${escapeHtml(includeAllLabel)}</option>` : "") +
      items.map((x) => `<option value="${escapeHtml(x)}">${escapeHtml(x)}</option>`).join("");
    if ([...selectEl.options].some((o) => o.value === prev)) selectEl.value = prev;
  }

  function initDropdowns() {
    populateSelectOptions(document.getElementById("stuGrade"), GRADES);
    populateSelectOptions(document.getElementById("stuSection"), SECTIONS.filter((s) => s !== "All"));
    populateSelectOptions(document.getElementById("examGrade"), GRADES);
    populateSelectOptions(document.getElementById("examSection"), SECTIONS);
    populateSelectOptions(document.getElementById("studentGradeFilter"), GRADES, "All Grades");
    populateSelectOptions(document.getElementById("studentSectionFilter"), SECTIONS.filter((s) => s !== "All"), "All Sections");
    populateSelectOptions(document.getElementById("reportGradeFilter"), GRADES, "All Grades");
    populateSelectOptions(document.getElementById("reportSectionFilter"), SECTIONS.filter((s) => s !== "All"), "All Sections");
  }

  function switchView(view) {
    if (view !== "omr") stopCamera();
    document.querySelectorAll(".view").forEach((el) => el.classList.remove("active"));
    document.getElementById(`view-${view}`).classList.add("active");
    document.querySelectorAll(".nav-btn").forEach((b) => {
      b.classList.toggle("active", b.dataset.view === view);
    });
    const titles = {
      dashboard: ["Dashboard", "Overview of students, exams, and marking activity"],
      students: ["Students", "Register, search, edit, and bulk import student rosters"],
      exams: ["Exams", "Configure exams, answer keys, custom marks, and A4 OMR sheets"],
      omr: ["OMR & Mark", "Camera/image answer-sheet review and automatic scoring"],
      reports: ["Reports", "Individual and consolidated results with CSV & PDF export"]
    };
    const [t, s] = titles[view] || titles.dashboard;
    document.getElementById("pageTitle").textContent = t;
    document.getElementById("pageSubtitle").textContent = s;
    renderAll();
  }

  function calculateExamTotal(exam) {
    return (exam.questions || []).reduce((sum, q) => sum + Number(q.mark || 0), 0);
  }

  function gradeExam(exam, answersMap) {
    const qs = exam.questions || [];
    let score = 0;
    let total = 0;
    let correct = 0;
    let wrong = 0;
    let blank = 0;
    let multi = 0;
    const details = qs.map((q) => {
      const m = Number(q.mark || 0);
      total += m;
      const marked = answersMap[q.number] || "";
      let status = "Wrong";
      let awarded = 0;
      if (!marked) {
        blank++;
        status = "Blank";
      } else if (marked === "MULTI") {
        multi++;
        status = "Multiple";
      } else if (q.correct && marked === q.correct) {
        correct++;
        awarded = m;
        score += m;
        status = "Correct";
      } else if (!q.correct) {
        status = "No Key";
      } else {
        wrong++;
        status = "Wrong";
      }
      return {
        number: q.number,
        correct: q.correct || "-",
        marked: marked || "-",
        status,
        maxMark: m,
        awarded
      };
    });
    const percent = total > 0 ? Math.round((score / total) * 1000) / 10 : 0;
    return { score, total, percent, correct, wrong, blank, multi, details };
  }

  // ---- Renderers ----
  function renderSchoolHeader() {
    document.getElementById("heroSchoolTitle").textContent = state.school.name;
    document.getElementById("sidebarSchoolName").textContent = state.school.name.length > 18 ? "Arabsa Exams" : state.school.name;
  }

  function renderDashboard() {
    document.getElementById("kpiStudents").textContent = state.students.length;
    document.getElementById("kpiExams").textContent = state.exams.length;
    document.getElementById("kpiResults").textContent = state.results.length;
    const avg = state.results.length
      ? (state.results.reduce((s, r) => s + Number(r.percent || 0), 0) / state.results.length).toFixed(1)
      : "0";
    document.getElementById("kpiAvg").textContent = `${avg}%`;

    const recentEl = document.getElementById("dashboardRecentResults");
    if (!state.results.length) {
      recentEl.innerHTML = `<div class="empty">No graded sheets yet. Open <strong>OMR &amp; Mark</strong> to score your first answer sheet.</div>`;
    } else {
      const rows = state.results.slice(0, 6).map((r) => `
        <tr>
          <td><strong>${escapeHtml(r.studentName)}</strong><br><span class="mono" style="color:var(--text-muted)">${escapeHtml(r.rollNumber)}</span></td>
          <td>${escapeHtml(r.examTitle)}</td>
          <td class="mono">${formatNum(r.score)} / ${formatNum(r.total)}</td>
          <td><span class="pill ${r.percent >= 50 ? "pill-green" : "pill-red"}">${formatNum(r.percent)}%</span></td>
        </tr>`).join("");
      recentEl.innerHTML = `<div class="table-wrap"><table><thead><tr><th>Student</th><th>Exam</th><th>Score</th><th>%</th></tr></thead><tbody>${rows}</tbody></table></div>`;
    }

    const actEl = document.getElementById("dashboardActivity");
    if (!state.activity.length) {
      actEl.innerHTML = `<div class="empty">No activity yet. Click <strong>Load Sample Data</strong> to try the system right away.</div>`;
    } else {
      actEl.innerHTML = state.activity.slice(0, 7).map((a) => `
        <div style="padding:8px 0;border-bottom:1px solid var(--border);font-size:0.85rem;">
          <div>${escapeHtml(a.text)}</div>
          <div style="font-size:0.74rem;color:var(--text-muted);">${escapeHtml(a.time)}</div>
        </div>`).join("");
    }
  }

  function renderStudents() {
    const q = document.getElementById("studentSearch").value.trim().toLowerCase();
    const g = document.getElementById("studentGradeFilter").value;
    const s = document.getElementById("studentSectionFilter").value;
    const list = state.students.filter((st) => {
      if (g && st.grade !== g) return false;
      if (s && st.section !== s) return false;
      if (q) {
        const hay = `${st.studentId} ${st.rollNumber} ${st.fullName}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });

    const wrap = document.getElementById("studentsTableWrap");
    if (!list.length) {
      wrap.innerHTML = `<div class="empty">No matching students found. Add a student manually or import a CSV file.</div>`;
      return;
    }
    wrap.innerHTML = `
      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Student ID</th>
              <th>OMR Roll #</th>
              <th>Full Name</th>
              <th>Grade</th>
              <th>Section</th>
              <th>Gender</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            ${list.map((st) => `
              <tr>
                <td class="mono">${escapeHtml(st.studentId)}</td>
                <td class="mono">${escapeHtml(st.rollNumber)}</td>
                <td><strong>${escapeHtml(st.fullName)}</strong></td>
                <td>${escapeHtml(st.grade)}</td>
                <td>${escapeHtml(st.section)}</td>
                <td>${escapeHtml(st.gender)}</td>
                <td>
                  <div class="btn-group">
                    <button class="btn btn-sm btn-outline" data-edit-student="${escapeHtml(st.id)}">Edit</button>
                    <button class="btn btn-sm btn-danger" data-del-student="${escapeHtml(st.id)}">Delete</button>
                  </div>
                </td>
              </tr>`).join("")}
          </tbody>
        </table>
      </div>`;
  }

  function statusPill(status) {
    if (status === "Active") return `<span class="pill pill-green">Active</span>`;
    if (status === "Completed") return `<span class="pill pill-amber">Completed</span>`;
    return `<span class="pill pill-gray">Draft</span>`;
  }

  function renderExams() {
    const q = document.getElementById("examSearch").value.trim().toLowerCase();
    const status = document.getElementById("examStatusFilter").value;
    const list = state.exams.filter((ex) => {
      if (status && ex.status !== status) return false;
      if (q && !`${ex.title} ${ex.subject}`.toLowerCase().includes(q)) return false;
      return true;
    });
    const grid = document.getElementById("examsGrid");
    if (!list.length) {
      grid.innerHTML = `<div class="empty" style="grid-column:1/-1;">No exams yet. Click <strong>+ Create Exam</strong> to build a 100-question exam.</div>`;
      return;
    }
    grid.innerHTML = list.map((ex) => {
      const keyedCount = (ex.questions || []).filter((x) => x.correct).length;
      const totalMarks = calculateExamTotal(ex);
      return `
        <div class="exam-card">
          <div style="display:flex;justify-content:space-between;align-items:start;gap:8px;">
            <div>
              <div style="font-weight:800;font-size:1rem;">${escapeHtml(ex.title)}</div>
              <div style="font-size:0.84rem;color:var(--primary);font-weight:600;">${escapeHtml(ex.subject)}</div>
            </div>
            ${statusPill(ex.status)}
          </div>
          <div class="exam-meta">
            <span>🎓 ${escapeHtml(ex.grade)} (${escapeHtml(ex.section)})</span>
            <span>❓ ${ex.questions.length} Qs</span>
            <span>🔑 ${keyedCount}/${ex.questions.length} keyed</span>
            <span>⭐ ${formatNum(totalMarks)} marks</span>
          </div>
          <div class="btn-group" style="margin-top:auto;">
            <button class="btn btn-sm btn-primary" data-key-exam="${escapeHtml(ex.id)}">Answer Key</button>
            <button class="btn btn-sm btn-outline" data-print-omr="${escapeHtml(ex.id)}">🖨️ A4 OMR</button>
            <button class="btn btn-sm btn-outline" data-edit-exam="${escapeHtml(ex.id)}">Edit</button>
            <button class="btn btn-sm btn-danger" data-del-exam="${escapeHtml(ex.id)}">Delete</button>
          </div>
        </div>`;
    }).join("");
  }

  function renderOmrSelectorsAndGrid() {
    const exSel = document.getElementById("omrExamSelect");
    const stSel = document.getElementById("omrStudentSelect");
    const prevEx = exSel.value;
    const prevSt = stSel.value;

    exSel.innerHTML = state.exams.length
      ? state.exams.map((e) => `<option value="${escapeHtml(e.id)}">${escapeHtml(e.title)} — ${escapeHtml(e.subject)} (${escapeHtml(e.grade)})</option>`).join("")
      : `<option value="">No exams — create an exam first</option>`;
    if ([...exSel.options].some((o) => o.value === prevEx)) exSel.value = prevEx;

    stSel.innerHTML = state.students.length
      ? state.students.map((s) => `<option value="${escapeHtml(s.id)}">${escapeHtml(s.fullName)} (${escapeHtml(s.rollNumber)} • ${escapeHtml(s.grade)} ${escapeHtml(s.section)})</option>`).join("")
      : `<option value="">No students — add/import students first</option>`;
    if ([...stSel.options].some((o) => o.value === prevSt)) stSel.value = prevSt;

    const exam = state.exams.find((e) => e.id === exSel.value);
    const grid = document.getElementById("omrQuestionsGrid");
    if (!exam) {
      grid.innerHTML = `<div class="empty">Create an exam first to start marking answer sheets.</div>`;
      updateOmrSummary();
      return;
    }

    grid.innerHTML = exam.questions.map((q) => {
      const val = omrAnswers[q.number] || "";
      const flagged = !val || val === "MULTI";
      return `
        <div class="q-row ${flagged ? "flagged" : ""}" data-qrow="${q.number}">
          <span class="q-num">${q.number}.</span>
          ${OPTIONS.map((opt) => `
            <button type="button" class="bubble-btn ${val === opt ? "selected" : ""}" data-omr-q="${q.number}" data-omr-opt="${opt}" title="Mark ${opt}">${opt}</button>
          `).join("")}
          <button type="button" class="bubble-btn multi ${val === "MULTI" ? "selected" : ""}" data-omr-q="${q.number}" data-omr-opt="MULTI" title="Multiple marks (scores 0)">M</button>
          <span class="mono" style="margin-left:auto;font-size:0.72rem;color:var(--text-muted);" title="Question mark">${formatNum(q.mark)}m</span>
        </div>`;
    }).join("");
    updateOmrSummary();
  }

  function updateOmrSummary() {
    const exam = state.exams.find((e) => e.id === document.getElementById("omrExamSelect").value);
    if (!exam) {
      document.getElementById("omrScoreText").textContent = "0 / 0";
      document.getElementById("omrPercentText").textContent = "0%";
      document.getElementById("omrCorrectText").textContent = "0";
      document.getElementById("omrWrongText").textContent = "0";
      document.getElementById("omrFlagText").textContent = "0";
      return;
    }
    const g = gradeExam(exam, omrAnswers);
    document.getElementById("omrScoreText").textContent = `${formatNum(g.score)} / ${formatNum(g.total)}`;
    document.getElementById("omrPercentText").textContent = `${formatNum(g.percent)}%`;
    document.getElementById("omrCorrectText").textContent = String(g.correct);
    document.getElementById("omrWrongText").textContent = String(g.wrong);
    document.getElementById("omrFlagText").textContent = String(g.blank + g.multi);
  }

  function getFilteredReports() {
    const exId = document.getElementById("reportExamFilter").value;
    const subj = document.getElementById("reportSubjectFilter").value;
    const grade = document.getElementById("reportGradeFilter").value;
    const sec = document.getElementById("reportSectionFilter").value;
    return state.results.filter((r) => {
      if (exId && r.examId !== exId) return false;
      if (subj && r.subject !== subj) return false;
      if (grade && r.grade !== grade) return false;
      if (sec && r.section !== sec) return false;
      return true;
    });
  }

  function renderReports() {
    const exSel = document.getElementById("reportExamFilter");
    const prevEx = exSel.value;
    exSel.innerHTML = `<option value="">All Exams</option>` +
      state.exams.map((e) => `<option value="${escapeHtml(e.id)}">${escapeHtml(e.title)} (${escapeHtml(e.subject)})</option>`).join("");
    if ([...exSel.options].some((o) => o.value === prevEx)) exSel.value = prevEx;

    const subjects = [...new Set([...state.exams.map((e) => e.subject), ...state.results.map((r) => r.subject)].filter(Boolean))];
    populateSelectOptions(document.getElementById("reportSubjectFilter"), subjects, "All Subjects");

    const list = getFilteredReports();
    document.getElementById("repCount").textContent = String(list.length);
    const avg = list.length ? (list.reduce((s, r) => s + r.percent, 0) / list.length).toFixed(1) : "0";
    const high = list.length ? Math.max(...list.map((r) => r.percent)).toFixed(1) : "0";
    const pass = list.length ? ((list.filter((r) => r.percent >= 50).length / list.length) * 100).toFixed(0) : "0";
    document.getElementById("repAvg").textContent = `${avg}%`;
    document.getElementById("repHigh").textContent = `${high}%`;
    document.getElementById("repPass").textContent = `${pass}%`;

    drawScoreChart(list);

    const wrap = document.getElementById("reportsTableWrap");
    if (!list.length) {
      wrap.innerHTML = `<div class="empty">No results match the selected filters.</div>`;
      return;
    }
    wrap.innerHTML = `
      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Roll #</th>
              <th>Student</th>
              <th>Grade/Sec</th>
              <th>Exam / Subject</th>
              <th>Correct</th>
              <th>Score</th>
              <th>%</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            ${list.map((r) => `
              <tr>
                <td class="mono">${escapeHtml(r.rollNumber)}</td>
                <td><strong>${escapeHtml(r.studentName)}</strong></td>
                <td>${escapeHtml(r.grade)} ${escapeHtml(r.section)}</td>
                <td>${escapeHtml(r.examTitle)}<br><span style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(r.subject)}</span></td>
                <td class="mono">${r.correct}/${r.questionCount}</td>
                <td class="mono">${formatNum(r.score)} / ${formatNum(r.total)}</td>
                <td><span class="pill ${r.percent >= 50 ? "pill-green" : "pill-red"}">${formatNum(r.percent)}%</span></td>
                <td>
                  <div class="btn-group">
                    <button class="btn btn-sm btn-outline" data-view-res="${escapeHtml(r.id)}">Breakdown</button>
                    <button class="btn btn-sm btn-danger" data-del-res="${escapeHtml(r.id)}">Delete</button>
                  </div>
                </td>
              </tr>`).join("")}
          </tbody>
        </table>
      </div>`;
  }

  function drawScoreChart(list) {
    const canvas = document.getElementById("scoreChart");
    const rect = canvas.getBoundingClientRect();
    const dpr = window.devicePixelRatio || 1;
    const width = Math.max(300, rect.width || 600);
    const height = Math.max(180, rect.height || 220);
    canvas.width = width * dpr;
    canvas.height = height * dpr;
    const ctx = canvas.getContext("2d");
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, width, height);

    const bins = [
      { label: "0–49%", count: 0, color: "#b3261e" },
      { label: "50–64%", count: 0, color: "#9a6a10" },
      { label: "65–79%", count: 0, color: "#2d7d63" },
      { label: "80–89%", count: 0, color: "#0a6047" },
      { label: "90–100%", count: 0, color: "#074634" }
    ];
    list.forEach((r) => {
      if (r.percent < 50) bins[0].count++;
      else if (r.percent < 65) bins[1].count++;
      else if (r.percent < 80) bins[2].count++;
      else if (r.percent < 90) bins[3].count++;
      else bins[4].count++;
    });

    const max = Math.max(1, ...bins.map((b) => b.count));
    const padX = 36;
    const padTop = 26;
    const padBot = 34;
    const chartW = width - padX * 2;
    const chartH = height - padTop - padBot;
    const slotW = chartW / bins.length;
    const barW = Math.min(68, slotW * 0.62);

    ctx.font = "600 12px -apple-system, BlinkMacSystemFont, sans-serif";
    ctx.textAlign = "center";

    ctx.strokeStyle = "#d5e0da";
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(padX, padTop + chartH);
    ctx.lineTo(width - padX, padTop + chartH);
    ctx.stroke();

    bins.forEach((b, i) => {
      const cx = padX + slotW * i + slotW / 2;
      const bh = (b.count / max) * chartH;
      const x = cx - barW / 2;
      const y = padTop + chartH - bh;
      ctx.fillStyle = b.color;
      ctx.beginPath();
      ctx.roundRect ? ctx.roundRect(x, y, barW, Math.max(2, bh), [6, 6, 0, 0]) : ctx.rect(x, y, barW, Math.max(2, bh));
      ctx.fill();

      ctx.fillStyle = "#15221c";
      ctx.fillText(String(b.count), cx, y - 6);
      ctx.fillStyle = "#4f635a";
      ctx.fillText(b.label, cx, padTop + chartH + 20);
    });
  }

  function renderAll() {
    renderSchoolHeader();
    renderDashboard();
    renderStudents();
    renderExams();
    renderOmrSelectorsAndGrid();
    renderReports();
  }

  // ---- CSV Parsing ----
  function parseCsvLine(line) {
    const out = [];
    let cur = "";
    let inQuotes = false;
    for (let i = 0; i < line.length; i++) {
      const ch = line[i];
      if (ch === '"') {
        if (inQuotes && line[i + 1] === '"') { cur += '"'; i++; }
        else inQuotes = !inQuotes;
      } else if (ch === "," && !inQuotes) {
        out.push(cur.trim());
        cur = "";
      } else {
        cur += ch;
      }
    }
    out.push(cur.trim());
    return out;
  }

  function normalizeHeader(h) {
    return h.toLowerCase().replace(/[^a-z0-9]/g, "");
  }

  function validateCsv(text) {
    const lines = text.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
    if (lines.length < 2) {
      return { valid: [], errors: ["Please include a header row and at least one student row."] };
    }
    const headers = parseCsvLine(lines[0]).map(normalizeHeader);
    const findCol = (aliases) => headers.findIndex((h) => aliases.includes(h));
    const idx = {
      studentId: findCol(["studentid", "id", "stuid"]),
      rollNumber: findCol(["omrrollnumber", "rollnumber", "rollno", "omrroll", "roll"]),
      fullName: findCol(["fullname", "name", "studentname"]),
      grade: findCol(["grade", "class"]),
      section: findCol(["section", "sec"]),
      gender: findCol(["gender", "sex"])
    };
    const missing = Object.entries(idx).filter(([, i]) => i === -1).map(([k]) => k);
    if (missing.length) {
      return { valid: [], errors: [`Missing required columns: ${missing.join(", ")}`] };
    }

    const existingIds = new Set(state.students.map((s) => s.studentId.toLowerCase()));
    const existingRolls = new Set(state.students.map((s) => s.rollNumber.toLowerCase()));
    const seenIds = new Set();
    const seenRolls = new Set();

    const valid = [];
    const errors = [];
    for (let i = 1; i < lines.length; i++) {
      const row = parseCsvLine(lines[i]);
      const st = {
        studentId: (row[idx.studentId] || "").trim(),
        rollNumber: (row[idx.rollNumber] || "").trim(),
        fullName: (row[idx.fullName] || "").trim(),
        grade: (row[idx.grade] || "").trim(),
        section: (row[idx.section] || "").trim().toUpperCase(),
        gender: (row[idx.gender] || "").trim()
      };
      const rowNum = i + 1;
      if (!st.studentId || !st.rollNumber || !st.fullName || !st.grade || !st.section || !st.gender) {
        errors.push(`Row ${rowNum}: Missing one or more required fields.`);
        continue;
      }
      if (existingIds.has(st.studentId.toLowerCase()) || seenIds.has(st.studentId.toLowerCase())) {
        errors.push(`Row ${rowNum}: Duplicate Student ID "${st.studentId}".`);
        continue;
      }
      if (existingRolls.has(st.rollNumber.toLowerCase()) || seenRolls.has(st.rollNumber.toLowerCase())) {
        errors.push(`Row ${rowNum}: Duplicate OMR Roll Number "${st.rollNumber}".`);
        continue;
      }
      seenIds.add(st.studentId.toLowerCase());
      seenRolls.add(st.rollNumber.toLowerCase());
      valid.push(st);
    }
    return { valid, errors };
  }

  // ---- Print Helpers ----
  function printOmrSheet(exam) {
    const area = document.getElementById("printArea");
    const qCount = exam.questions.length;
    const perCol = Math.ceil(qCount / 4);
    const colsHtml = [0, 1, 2, 3].map((c) => {
      const start = c * perCol;
      const slice = exam.questions.slice(start, start + perCol);
      if (!slice.length) return "";
      return `<div class="omr-print-col">${slice.map((q) => `
        <div class="omr-print-row">
          <strong>${String(q.number).padStart(2, "0")}.</strong>
          <span>${OPTIONS.map((o) => `<span class="omr-print-bubble">${o}</span>`).join("")}</span>
        </div>`).join("")}</div>`;
    }).join("");

    area.innerHTML = `
      <div class="omr-print-sheet">
        <div class="omr-print-header">
          <div>
            <div style="font-size:16px;font-weight:800;">${escapeHtml(state.school.name)}</div>
            <div style="font-size:13px;font-weight:700;margin-top:2px;">${escapeHtml(exam.title)} — ${escapeHtml(exam.subject)}</div>
            <div style="font-size:11px;margin-top:3px;">Grade: ${escapeHtml(exam.grade)} &nbsp;|&nbsp; Section: ${escapeHtml(exam.section)} &nbsp;|&nbsp; Questions: ${qCount} &nbsp;|&nbsp; Total Marks: ${formatNum(calculateExamTotal(exam))}</div>
          </div>
          <div style="font-size:11px;min-width:220px;line-height:1.8;">
            <div>Student Name: ______________________</div>
            <div>Student ID: ________________________</div>
            <div>OMR Roll #: _______________________</div>
          </div>
        </div>
        <div style="font-size:10px;margin-bottom:8px;">Instructions: Completely shade ONE bubble (A, B, C, or D) per question using a dark pen or HB pencil. Blank or multiple marks score 0.</div>
        <div class="omr-print-cols">${colsHtml}</div>
      </div>`;
    window.print();
  }

  function printConsolidatedReport() {
    const list = getFilteredReports();
    if (!list.length) { toast("No results to print.", true); return; }
    const avg = (list.reduce((s, r) => s + r.percent, 0) / list.length).toFixed(1);
    const area = document.getElementById("printArea");
    area.innerHTML = `
      <div class="omr-print-sheet">
        <div style="border-bottom:2px solid #000;padding-bottom:8px;margin-bottom:12px;">
          <div style="font-size:18px;font-weight:800;">${escapeHtml(state.school.name)}</div>
          <div style="font-size:13px;">Consolidated Examination Report • Academic Year ${escapeHtml(state.school.academicYear)}</div>
          <div style="font-size:11px;margin-top:4px;">Records: ${list.length} &nbsp;|&nbsp; Average Score: ${avg}% &nbsp;|&nbsp; Printed: ${escapeHtml(new Date().toLocaleString())}</div>
        </div>
        <table style="width:100%;border-collapse:collapse;font-size:11px;">
          <thead>
            <tr style="background:#eee;">
              <th style="border:1px solid #000;padding:5px;">Roll #</th>
              <th style="border:1px solid #000;padding:5px;">Student Name</th>
              <th style="border:1px solid #000;padding:5px;">Grade/Sec</th>
              <th style="border:1px solid #000;padding:5px;">Exam</th>
              <th style="border:1px solid #000;padding:5px;">Subject</th>
              <th style="border:1px solid #000;padding:5px;">Score</th>
              <th style="border:1px solid #000;padding:5px;">Percent</th>
            </tr>
          </thead>
          <tbody>
            ${list.map((r) => `
              <tr>
                <td style="border:1px solid #000;padding:5px;">${escapeHtml(r.rollNumber)}</td>
                <td style="border:1px solid #000;padding:5px;">${escapeHtml(r.studentName)}</td>
                <td style="border:1px solid #000;padding:5px;">${escapeHtml(r.grade)} ${escapeHtml(r.section)}</td>
                <td style="border:1px solid #000;padding:5px;">${escapeHtml(r.examTitle)}</td>
                <td style="border:1px solid #000;padding:5px;">${escapeHtml(r.subject)}</td>
                <td style="border:1px solid #000;padding:5px;">${formatNum(r.score)} / ${formatNum(r.total)}</td>
                <td style="border:1px solid #000;padding:5px;">${formatNum(r.percent)}%</td>
              </tr>`).join("")}
          </tbody>
        </table>
      </div>`;
    window.print();
  }

  // ---- Camera ----
  async function startCamera() {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      toast("Camera API is unavailable in this browser. Use Upload Image instead.", true);
      return;
    }
    try {
      stopCamera();
      cameraStream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment" } });
      const box = document.getElementById("omrCaptureBox");
      box.innerHTML = `<video id="omrVideo" autoplay playsinline></video><div class="capture-guide"></div>`;
      document.getElementById("omrVideo").srcObject = cameraStream;
      document.getElementById("btnCapturePhoto").style.display = "inline-flex";
      document.getElementById("btnStopCamera").style.display = "inline-flex";
    } catch (err) {
      toast("Could not access camera. Check browser permissions or upload an image.", true);
    }
  }

  function stopCamera() {
    if (cameraStream) {
      cameraStream.getTracks().forEach((t) => t.stop());
      cameraStream = null;
    }
    const cap = document.getElementById("btnCapturePhoto");
    const stp = document.getElementById("btnStopCamera");
    if (cap) cap.style.display = "none";
    if (stp) stp.style.display = "none";
  }

  function captureSnapshot() {
    const video = document.getElementById("omrVideo");
    if (!video) return;
    const canvas = document.createElement("canvas");
    canvas.width = video.videoWidth || 640;
    canvas.height = video.videoHeight || 480;
    canvas.getContext("2d").drawImage(video, 0, 0, canvas.width, canvas.height);
    const dataUrl = canvas.toDataURL("image/jpeg", 0.9);
    stopCamera();
    document.getElementById("omrCaptureBox").innerHTML = `<img src="${dataUrl}" alt="Captured OMR sheet" />`;
    toast("Snapshot captured. Review bubbles on the right.");
  }

  // ---- Sample Data ----
  function loadSampleData() {
    const sampleStudents = [
      { id: uid(), studentId: "ARB-2026-001", rollNumber: "1001", fullName: "Abebe Kebede", grade: "Grade 8", section: "A", gender: "Male" },
      { id: uid(), studentId: "ARB-2026-002", rollNumber: "1002", fullName: "Bontu Tadesse", grade: "Grade 8", section: "A", gender: "Female" },
      { id: uid(), studentId: "ARB-2026-003", rollNumber: "1003", fullName: "Chala Bekele", grade: "Grade 8", section: "A", gender: "Male" }
    ];
    sampleStudents.forEach((st) => {
      if (!state.students.some((e) => e.studentId === st.studentId)) state.students.push(st);
    });

    if (!state.exams.some((e) => e.title === "Grade 8 Mathematics Midterm")) {
      const questions = Array.from({ length: 20 }, (_, i) => ({
        number: i + 1,
        correct: OPTIONS[i % 4],
        mark: i < 10 ? 2 : 3
      }));
      const exam = {
        id: uid(),
        title: "Grade 8 Mathematics Midterm",
        subject: "Mathematics",
        grade: "Grade 8",
        section: "A",
        status: "Active",
        date: new Date().toISOString().slice(0, 10),
        questions
      };
      state.exams.push(exam);

      const abebe = state.students.find((s) => s.studentId === "ARB-2026-001");
      if (abebe) {
        const sampleAns = {};
        questions.forEach((q, idx) => { sampleAns[q.number] = idx % 5 === 0 ? "B" : q.correct; });
        const g = gradeExam(exam, sampleAns);
        state.results.unshift({
          id: uid(),
          examId: exam.id,
          examTitle: exam.title,
          subject: exam.subject,
          studentId: abebe.studentId,
          rollNumber: abebe.rollNumber,
          studentName: abebe.fullName,
          grade: abebe.grade,
          section: abebe.section,
          questionCount: questions.length,
          ...g,
          gradedAt: new Date().toISOString()
        });
      }
    }
    logActivity("Loaded sample students, exam, and graded result.");
    saveState();
    renderAll();
    toast("Sample data loaded!");
  }

  // ---- Event Wiring ----
  document.querySelectorAll(".nav-btn").forEach((btn) => {
    btn.addEventListener("click", () => switchView(btn.dataset.view));
  });
  document.querySelectorAll("[data-goto]").forEach((btn) => {
    btn.addEventListener("click", () => switchView(btn.dataset.goto));
  });
  document.querySelectorAll("[data-close]").forEach((btn) => {
    btn.addEventListener("click", () => closeModal(btn.dataset.close));
  });

  document.getElementById("btnLoadSampleData").addEventListener("click", loadSampleData);
  document.getElementById("btnQuickNewExam").addEventListener("click", () => openExamModal(null));
  document.getElementById("btnOpenCreateExam").addEventListener("click", () => openExamModal(null));

  // Settings
  function openSettings() {
    document.getElementById("setSchoolName").value = state.school.name;
    document.getElementById("setAcademicYear").value = state.school.academicYear;
    openModal("settingsModal");
  }
  document.getElementById("btnSchoolSettings").addEventListener("click", openSettings);
  document.getElementById("btnMobileSettings").addEventListener("click", openSettings);
  document.getElementById("settingsForm").addEventListener("submit", (e) => {
    e.preventDefault();
    state.school.name = document.getElementById("setSchoolName").value.trim();
    state.school.academicYear = document.getElementById("setAcademicYear").value.trim();
    logActivity(`Updated school setup to ${state.school.name} (${state.school.academicYear}).`);
    saveState();
    closeModal("settingsModal");
    renderAll();
    toast("School settings saved.");
  });

  document.getElementById("btnBackupData").addEventListener("click", () => {
    downloadFile("arabsa-exams-backup.json", JSON.stringify(state, null, 2), "application/json");
    toast("Backup JSON downloaded.");
  });

  // Students
  function openStudentModal(student) {
    document.getElementById("studentModalTitle").textContent = student ? "Edit Student" : "Add Student";
    document.getElementById("stuEditId").value = student ? student.id : "";
    document.getElementById("stuStudentId").value = student ? student.studentId : "";
    document.getElementById("stuRoll").value = student ? student.rollNumber : "";
    document.getElementById("stuFullName").value = student ? student.fullName : "";
    document.getElementById("stuGrade").value = student ? student.grade : GRADES[0];
    document.getElementById("stuSection").value = student ? student.section : "A";
    document.getElementById("stuGender").value = student ? student.gender : "Male";
    openModal("studentModal");
  }
  document.getElementById("btnOpenAddStudent").addEventListener("click", () => openStudentModal(null));
  document.getElementById("studentForm").addEventListener("submit", (e) => {
    e.preventDefault();
    const editId = document.getElementById("stuEditId").value;
    const record = {
      id: editId || uid(),
      studentId: document.getElementById("stuStudentId").value.trim(),
      rollNumber: document.getElementById("stuRoll").value.trim(),
      fullName: document.getElementById("stuFullName").value.trim(),
      grade: document.getElementById("stuGrade").value,
      section: document.getElementById("stuSection").value,
      gender: document.getElementById("stuGender").value
    };
    const dupId = state.students.some((s) => s.id !== editId && s.studentId.toLowerCase() === record.studentId.toLowerCase());
    const dupRoll = state.students.some((s) => s.id !== editId && s.rollNumber.toLowerCase() === record.rollNumber.toLowerCase());
    if (dupId) { toast("Student ID already exists.", true); return; }
    if (dupRoll) { toast("OMR Roll Number already exists.", true); return; }
    if (editId) {
      const i = state.students.findIndex((s) => s.id === editId);
      if (i !== -1) state.students[i] = record;
      logActivity(`Updated student ${record.fullName}.`);
    } else {
      state.students.unshift(record);
      logActivity(`Added student ${record.fullName} (${record.studentId}).`);
    }
    saveState();
    closeModal("studentModal");
    renderAll();
    toast("Student saved.");
  });

  ["studentSearch", "studentGradeFilter", "studentSectionFilter"].forEach((id) => {
    document.getElementById(id).addEventListener("input", renderStudents);
    document.getElementById(id).addEventListener("change", renderStudents);
  });

  document.getElementById("studentsTableWrap").addEventListener("click", (e) => {
    const editId = e.target.dataset.editStudent;
    const delId = e.target.dataset.delStudent;
    if (editId) {
      const st = state.students.find((s) => s.id === editId);
      if (st) openStudentModal(st);
    }
    if (delId) {
      const st = state.students.find((s) => s.id === delId);
      if (st && confirm(`Delete student ${st.fullName}?`)) {
        state.students = state.students.filter((s) => s.id !== delId);
        logActivity(`Deleted student ${st.fullName}.`);
        saveState();
        renderAll();
        toast("Student deleted.");
      }
    }
  });

  // CSV Import
  document.getElementById("btnDownloadSampleCsv").addEventListener("click", () => {
    downloadFile("arabsa-sample-students.csv", SAMPLE_CSV, "text/csv;charset=utf-8;");
  });
  document.getElementById("btnOpenCsvImport").addEventListener("click", () => {
    pendingCsvValidRows = [];
    document.getElementById("csvPreviewWrap").innerHTML = "";
    document.getElementById("btnCommitCsv").disabled = true;
    openModal("csvModal");
  });
  document.getElementById("csvFileInput").addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      document.getElementById("csvTextArea").value = String(reader.result || "");
      runCsvValidation();
    };
    reader.readAsText(file);
  });
  function runCsvValidation() {
    const { valid, errors } = validateCsv(document.getElementById("csvTextArea").value);
    pendingCsvValidRows = valid;
    document.getElementById("btnCommitCsv").disabled = valid.length === 0;
    let html = "";
    if (errors.length) {
      html += `<div class="notice warn"><strong>${errors.length} issue(s) found:</strong><br>${errors.slice(0, 10).map(escapeHtml).join("<br>")}</div>`;
    }
    if (valid.length) {
      html += `<div class="notice"><strong>${valid.length} valid student row(s)</strong> ready to import.</div>`;
      html += `<div class="table-wrap"><table><thead><tr><th>Student ID</th><th>Roll #</th><th>Full Name</th><th>Grade</th><th>Sec</th><th>Gender</th></tr></thead><tbody>` +
        valid.slice(0, 15).map((r) => `<tr><td class="mono">${escapeHtml(r.studentId)}</td><td class="mono">${escapeHtml(r.rollNumber)}</td><td>${escapeHtml(r.fullName)}</td><td>${escapeHtml(r.grade)}</td><td>${escapeHtml(r.section)}</td><td>${escapeHtml(r.gender)}</td></tr>`).join("") +
        `</tbody></table></div>`;
    }
    document.getElementById("csvPreviewWrap").innerHTML = html;
  }
  document.getElementById("btnParseCsv").addEventListener("click", runCsvValidation);
  document.getElementById("btnCommitCsv").addEventListener("click", () => {
    if (!pendingCsvValidRows.length) return;
    pendingCsvValidRows.forEach((r) => state.students.unshift({ id: uid(), ...r }));
    logActivity(`Imported ${pendingCsvValidRows.length} student(s) from CSV.`);
    const count = pendingCsvValidRows.length;
    pendingCsvValidRows = [];
    saveState();
    closeModal("csvModal");
    renderAll();
    toast(`Imported ${count} students!`);
  });

  // Exams
  function openExamModal(exam) {
    document.getElementById("examModalTitle").textContent = exam ? "Edit Examination" : "Create Examination";
    document.getElementById("examEditId").value = exam ? exam.id : "";
    document.getElementById("examTitle").value = exam ? exam.title : "";
    document.getElementById("examSubject").value = exam ? exam.subject : "";
    document.getElementById("examGrade").value = exam ? exam.grade : "Grade 8";
    document.getElementById("examSection").value = exam ? exam.section : "All";
    document.getElementById("examQCount").value = exam ? exam.questions.length : 100;
    document.getElementById("examDefaultMark").value = exam ? (exam.questions[0]?.mark ?? 1) : 1;
    document.getElementById("examStatus").value = exam ? exam.status : "Active";
    document.getElementById("examDate").value = exam ? (exam.date || "") : new Date().toISOString().slice(0, 10);
    openModal("examModal");
  }
  document.getElementById("examForm").addEventListener("submit", (e) => {
    e.preventDefault();
    const editId = document.getElementById("examEditId").value;
    const qCount = Math.min(100, Math.max(1, parseInt(document.getElementById("examQCount").value, 10) || 100));
    const defaultMark = Math.max(0.25, parseFloat(document.getElementById("examDefaultMark").value) || 1);
    const existing = editId ? state.exams.find((x) => x.id === editId) : null;
    const questions = Array.from({ length: qCount }, (_, i) => {
      const prev = existing?.questions?.[i];
      return {
        number: i + 1,
        correct: prev ? prev.correct : "",
        mark: prev ? prev.mark : defaultMark
      };
    });
    const record = {
      id: editId || uid(),
      title: document.getElementById("examTitle").value.trim(),
      subject: document.getElementById("examSubject").value.trim(),
      grade: document.getElementById("examGrade").value,
      section: document.getElementById("examSection").value,
      status: document.getElementById("examStatus").value,
      date: document.getElementById("examDate").value,
      questions
    };
    if (editId) {
      const i = state.exams.findIndex((x) => x.id === editId);
      if (i !== -1) state.exams[i] = record;
      logActivity(`Updated exam ${record.title}.`);
    } else {
      state.exams.unshift(record);
      logActivity(`Created exam ${record.title} (${qCount} questions).`);
    }
    saveState();
    closeModal("examModal");
    renderAll();
    toast("Exam saved.");
  });

  ["examSearch", "examStatusFilter"].forEach((id) => {
    document.getElementById(id).addEventListener("input", renderExams);
    document.getElementById(id).addEventListener("change", renderExams);
  });

  document.getElementById("examsGrid").addEventListener("click", (e) => {
    const keyId = e.target.dataset.keyExam;
    const printId = e.target.dataset.printOmr;
    const editId = e.target.dataset.editExam;
    const delId = e.target.dataset.delExam;
    if (keyId) openKeyModal(keyId);
    if (printId) {
      const ex = state.exams.find((x) => x.id === printId);
      if (ex) printOmrSheet(ex);
    }
    if (editId) {
      const ex = state.exams.find((x) => x.id === editId);
      if (ex) openExamModal(ex);
    }
    if (delId) {
      const ex = state.exams.find((x) => x.id === delId);
      if (ex && confirm(`Delete exam "${ex.title}"?`)) {
        state.exams = state.exams.filter((x) => x.id !== delId);
        logActivity(`Deleted exam ${ex.title}.`);
        saveState();
        renderAll();
        toast("Exam deleted.");
      }
    }
  });

  // Answer Key Modal
  function openKeyModal(examId) {
    const ex = state.exams.find((x) => x.id === examId);
    if (!ex) return;
    activeKeyExamId = examId;
    activeKeyDraft = ex.questions.map((q) => ({ ...q }));
    document.getElementById("keyModalTitle").textContent = `Answer Key: ${ex.title}`;
    document.getElementById("keyModalSubtitle").textContent = `${ex.subject} • ${ex.grade} (${ex.section}) • ${ex.questions.length} questions`;
    renderKeyGrid();
    openModal("keyModal");
  }
  function renderKeyGrid() {
    const total = activeKeyDraft.reduce((s, q) => s + Number(q.mark || 0), 0);
    document.getElementById("keyTotalMarksText").textContent = `Total Marks: ${formatNum(total)}`;
    document.getElementById("keyGrid").innerHTML = activeKeyDraft.map((q, idx) => `
      <div class="q-row">
        <span class="q-num">${q.number}.</span>
        ${OPTIONS.map((opt) => `<button type="button" class="bubble-btn ${q.correct === opt ? "selected" : ""}" data-key-idx="${idx}" data-key-opt="${opt}">${opt}</button>`).join("")}
        <input class="mark-input" type="number" step="0.25" min="0" value="${q.mark}" data-key-mark="${idx}" aria-label="Mark for question ${q.number}" />
      </div>`).join("");
  }
  document.getElementById("keyGrid").addEventListener("click", (e) => {
    const idx = e.target.dataset.keyIdx;
    const opt = e.target.dataset.keyOpt;
    if (idx !== undefined && opt) {
      const i = Number(idx);
      activeKeyDraft[i].correct = activeKeyDraft[i].correct === opt ? "" : opt;
      renderKeyGrid();
    }
  });
  document.getElementById("keyGrid").addEventListener("input", (e) => {
    const idx = e.target.dataset.keyMark;
    if (idx !== undefined) {
      activeKeyDraft[Number(idx)].mark = Math.max(0, parseFloat(e.target.value) || 0);
      const total = activeKeyDraft.reduce((s, q) => s + Number(q.mark || 0), 0);
      document.getElementById("keyTotalMarksText").textContent = `Total Marks: ${formatNum(total)}`;
    }
  });
  document.getElementById("btnApplyBulkMark").addEventListener("click", () => {
    const m = Math.max(0.25, parseFloat(document.getElementById("bulkMarkInput").value) || 1);
    activeKeyDraft.forEach((q) => { q.mark = m; });
    renderKeyGrid();
  });
  document.getElementById("btnSaveAnswerKey").addEventListener("click", () => {
    const ex = state.exams.find((x) => x.id === activeKeyExamId);
    if (!ex) return;
    ex.questions = activeKeyDraft;
    logActivity(`Updated answer key for ${ex.title}.`);
    saveState();
    closeModal("keyModal");
    renderAll();
    toast("Answer key saved.");
  });

  // OMR View
  document.getElementById("omrExamSelect").addEventListener("change", () => {
    omrAnswers = {};
    renderOmrSelectorsAndGrid();
  });
  document.getElementById("omrQuestionsGrid").addEventListener("click", (e) => {
    const q = e.target.dataset.omrQ;
    const opt = e.target.dataset.omrOpt;
    if (!q || !opt) return;
    omrAnswers[q] = omrAnswers[q] === opt ? "" : opt;
    renderOmrSelectorsAndGrid();
  });
  document.getElementById("btnClearOmrAnswers").addEventListener("click", () => {
    omrAnswers = {};
    renderOmrSelectorsAndGrid();
  });
  document.getElementById("btnStartCamera").addEventListener("click", startCamera);
  document.getElementById("btnCapturePhoto").addEventListener("click", captureSnapshot);
  document.getElementById("btnStopCamera").addEventListener("click", stopCamera);
  document.getElementById("omrImageUpload").addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (!file) return;
    stopCamera();
    const reader = new FileReader();
    reader.onload = () => {
      document.getElementById("omrCaptureBox").innerHTML = `<img src="${reader.result}" alt="Uploaded answer sheet" />`;
      toast("Image loaded. Review answers on the right.");
    };
    reader.readAsDataURL(file);
  });
  document.getElementById("btnPrintSelectedOmr").addEventListener("click", () => {
    const ex = state.exams.find((x) => x.id === document.getElementById("omrExamSelect").value);
    if (!ex) { toast("Please select an exam first.", true); return; }
    printOmrSheet(ex);
  });
  document.getElementById("btnSaveOmrResult").addEventListener("click", () => {
    const ex = state.exams.find((x) => x.id === document.getElementById("omrExamSelect").value);
    const st = state.students.find((s) => s.id === document.getElementById("omrStudentSelect").value);
    if (!ex) { toast("Please select an exam.", true); return; }
    if (!st) { toast("Please select a student.", true); return; }
    const g = gradeExam(ex, omrAnswers);
    const result = {
      id: uid(),
      examId: ex.id,
      examTitle: ex.title,
      subject: ex.subject,
      studentId: st.studentId,
      rollNumber: st.rollNumber,
      studentName: st.fullName,
      grade: st.grade,
      section: st.section,
      questionCount: ex.questions.length,
      ...g,
      gradedAt: new Date().toISOString()
    };
    const existingIdx = state.results.findIndex((r) => r.examId === ex.id && r.studentId === st.studentId);
    if (existingIdx !== -1) state.results[existingIdx] = result;
    else state.results.unshift(result);
    logActivity(`Graded ${st.fullName} on ${ex.title}: ${formatNum(g.score)}/${formatNum(g.total)} (${formatNum(g.percent)}%).`);
    saveState();
    renderAll();
    toast(`Saved: ${st.fullName} — ${formatNum(g.score)}/${formatNum(g.total)} (${formatNum(g.percent)}%)`);
  });

  // Reports
  ["reportExamFilter", "reportSubjectFilter", "reportGradeFilter", "reportSectionFilter"].forEach((id) => {
    document.getElementById(id).addEventListener("change", renderReports);
  });
  document.getElementById("btnExportReportCsv").addEventListener("click", () => {
    const list = getFilteredReports();
    if (!list.length) { toast("No results to export.", true); return; }
    const header = ["Roll Number", "Student ID", "Full Name", "Grade", "Section", "Exam", "Subject", "Correct", "Wrong", "Blank", "Multiple", "Score", "Total Marks", "Percent"];
    const rows = list.map((r) => [
      r.rollNumber, r.studentId, r.studentName, r.grade, r.section,
      r.examTitle, r.subject, r.correct, r.wrong, r.blank, r.multi,
      formatNum(r.score), formatNum(r.total), formatNum(r.percent)
    ].map(safeCsvCell).join(","));
    downloadFile("arabsa-exam-report.csv", [header.join(","), ...rows].join("\n"), "text/csv;charset=utf-8;");
    toast("CSV report downloaded.");
  });
  document.getElementById("btnPrintReportPdf").addEventListener("click", printConsolidatedReport);

  document.getElementById("reportsTableWrap").addEventListener("click", (e) => {
    const viewId = e.target.dataset.viewRes;
    const delId = e.target.dataset.delRes;
    if (viewId) {
      const r = state.results.find((x) => x.id === viewId);
      if (!r) return;
      document.getElementById("breakdownTitle").textContent = `${r.studentName} (${r.rollNumber})`;
      document.getElementById("breakdownSubtitle").textContent = `${r.examTitle} • ${r.subject} • ${formatNum(r.score)} / ${formatNum(r.total)} (${formatNum(r.percent)}%)`;
      document.getElementById("breakdownBody").innerHTML = `
        <div class="table-wrap">
          <table>
            <thead><tr><th>Q#</th><th>Marked</th><th>Answer Key</th><th>Status</th><th>Marks</th></tr></thead>
            <tbody>
              ${(r.details || []).map((d) => `
                <tr>
                  <td class="mono">${d.number}</td>
                  <td class="mono">${escapeHtml(d.marked)}</td>
                  <td class="mono">${escapeHtml(d.correct)}</td>
                  <td><span class="pill ${d.status === "Correct" ? "pill-green" : d.status === "Wrong" ? "pill-red" : "pill-amber"}">${escapeHtml(d.status)}</span></td>
                  <td class="mono">${formatNum(d.awarded)} / ${formatNum(d.maxMark)}</td>
                </tr>`).join("")}
            </tbody>
          </table>
        </div>`;
      openModal("breakdownModal");
    }
    if (delId) {
      const r = state.results.find((x) => x.id === delId);
      if (r && confirm(`Delete result for ${r.studentName}?`)) {
        state.results = state.results.filter((x) => x.id !== delId);
        saveState();
        renderAll();
        toast("Result deleted.");
      }
    }
  });

  window.addEventListener("resize", () => {
    if (document.getElementById("view-reports").classList.contains("active")) {
      drawScoreChart(getFilteredReports());
    }
  });

  initDropdowns();
  renderAll();
})();
