import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Student Record Management System
 * Backend: Java (built-in HttpServer)   Frontend: HTML + CSS
 * Storage: students.txt (tab-separated file)
 */
public class Main {

    static final int PORT = 8080;
    static final Path DATA_FILE = Paths.get("students.txt");
    static final List<Student> students = new ArrayList<>();
    static int nextId = 1;

    // ---------- Model ----------
    static class Student {
        int id;
        String name, roll, branch, year;
        double cgpa;

        Student(int id, String name, String roll, String branch, String year, double cgpa) {
            this.id = id; this.name = name; this.roll = roll;
            this.branch = branch; this.year = year; this.cgpa = cgpa;
        }
    }

    // ---------- Entry point ----------
    public static void main(String[] args) throws IOException {
        loadData();
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/", Main::handleHome);
        server.createContext("/add", Main::handleAdd);
        server.createContext("/edit", Main::handleEdit);
        server.createContext("/delete", Main::handleDelete);
        server.createContext("/style.css", Main::handleCss);
        server.start();
        System.out.println("Server running at http://localhost:" + PORT);
    }

    // ---------- Handlers ----------
    static void handleHome(HttpExchange ex) throws IOException {
        if (!ex.getRequestURI().getPath().equals("/")) { send(ex, 404, page("Not Found", "<p>Page not found.</p>")); return; }
        String q = query(ex).getOrDefault("q", "").trim().toLowerCase();

        StringBuilder rows = new StringBuilder();
        double total = 0; int count = 0;
        for (Student s : students) {
            if (!q.isEmpty() && !(s.name.toLowerCase().contains(q)
                    || s.roll.toLowerCase().contains(q) || s.branch.toLowerCase().contains(q))) continue;
            count++; total += s.cgpa;
            rows.append("<tr><td data-label='Roll No'>").append(esc(s.roll)).append("</td><td data-label='Name'>").append(esc(s.name))
                .append("</td><td data-label='Branch'>").append(esc(s.branch)).append("</td><td data-label='Year'>").append(esc(s.year))
                .append("</td><td data-label='CGPA'>").append(String.format("%.2f", s.cgpa)).append("</td><td class='actions' data-label='Actions'>")
                .append("<a class='btn small' href='/edit?id=").append(s.id).append("'>Edit</a>")
                .append("<form method='post' action='/delete' onsubmit=\"return confirm('Delete this record?')\">")
                .append("<input type='hidden' name='id' value='").append(s.id).append("'>")
                .append("<button class='btn small danger'>Delete</button></form></td></tr>");
        }
        if (count == 0) rows.append("<tr><td colspan='6' class='empty'>No students found.</td></tr>");

        String avg = count == 0 ? "0.00" : String.format("%.2f", total / count);
        String body =
            "<div class='stats'><div class='card'><h3>" + count + "</h3><p>Students</p></div>"
          + "<div class='card'><h3>" + avg + "</h3><p>Average CGPA</p></div></div>"
          + "<div class='toolbar'><form method='get' action='/'>"
          + "<input type='text' name='q' placeholder='Search by name, roll no or branch' value='" + esc(q) + "'>"
          + "<button class='btn'>Search</button></form>"
          + "<a class='btn primary' href='/add'>+ Add Student</a></div>"
          + "<table><thead><tr><th>Roll No</th><th>Name</th><th>Branch</th><th>Year</th><th>CGPA</th><th>Actions</th></tr></thead><tbody>"
          + rows + "</tbody></table>";
        send(ex, 200, page("Student Records", body));
    }

    static void handleAdd(HttpExchange ex) throws IOException {
        if (ex.getRequestMethod().equals("POST")) {
            Map<String, String> f = form(ex);
            String err = validate(f);
            if (err != null) { send(ex, 400, page("Add Student", formHtml("/add", null, f, err))); return; }
            students.add(new Student(nextId++, clean(f.get("name")), clean(f.get("roll")),
                    clean(f.get("branch")), clean(f.get("year")), Double.parseDouble(f.get("cgpa"))));
            saveData();
            redirect(ex, "/");
        } else {
            send(ex, 200, page("Add Student", formHtml("/add", null, new HashMap<>(), null)));
        }
    }

    static void handleEdit(HttpExchange ex) throws IOException {
        if (ex.getRequestMethod().equals("POST")) {
            Map<String, String> f = form(ex);
            Student s = find(f.get("id"));
            if (s == null) { redirect(ex, "/"); return; }
            String err = validate(f);
            if (err != null) { send(ex, 400, page("Edit Student", formHtml("/edit", s, f, err))); return; }
            s.name = clean(f.get("name")); s.roll = clean(f.get("roll"));
            s.branch = clean(f.get("branch")); s.year = clean(f.get("year"));
            s.cgpa = Double.parseDouble(f.get("cgpa"));
            saveData();
            redirect(ex, "/");
        } else {
            Student s = find(query(ex).get("id"));
            if (s == null) { redirect(ex, "/"); return; }
            Map<String, String> f = new HashMap<>();
            f.put("name", s.name); f.put("roll", s.roll); f.put("branch", s.branch);
            f.put("year", s.year); f.put("cgpa", String.valueOf(s.cgpa));
            send(ex, 200, page("Edit Student", formHtml("/edit", s, f, null)));
        }
    }

    static void handleDelete(HttpExchange ex) throws IOException {
        if (ex.getRequestMethod().equals("POST")) {
            Student s = find(form(ex).get("id"));
            if (s != null) { students.remove(s); saveData(); }
        }
        redirect(ex, "/");
    }

    static void handleCss(HttpExchange ex) throws IOException {
        Path css = Paths.get("static", "style.css");
        byte[] bytes = Files.exists(css) ? Files.readAllBytes(css) : new byte[0];
        ex.getResponseHeaders().set("Content-Type", "text/css; charset=utf-8");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }

    // ---------- HTML helpers ----------
    static String page(String title, String body) {
        return "<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'>"
             + "<meta name='viewport' content='width=device-width, initial-scale=1, viewport-fit=cover'>"
             + "<meta name='theme-color' content='#5b4bdb'>"
             + "<title>" + esc(title) + " | Student Manager</title>"
             + "<link rel='stylesheet' href='/style.css'></head><body>"
             + "<header><div class='container header-inner'><a class='logo' href='/'><span class='logo-mark'>SM</span><span>Student Manager</span></a>"
             + "<a class='header-add' href='/add' aria-label='Add student'>+</a></div></header>"
             + "<main class='container'><div class='page-heading'><p class='eyebrow'>Dashboard</p><h1>" + esc(title) + "</h1></div>" + body + "</main>"
             + "<nav class='bottom-nav' aria-label='Main navigation'>"
             + "<a class='active' href='/'><span>⌂</span>Home</a>"
             + "<a href='/add'><span>＋</span>Add</a>"
             + "</nav>"
             + "<footer>Final Year Project &middot; Java</footer></body></html>";
    }

    static String formHtml(String action, Student s, Map<String, String> v, String error) {
        StringBuilder sb = new StringBuilder("<form class='form' method='post' action='" + action + "'>");
        if (error != null) sb.append("<div class='error'>").append(esc(error)).append("</div>");
        if (s != null) sb.append("<input type='hidden' name='id' value='").append(s.id).append("'>");
        sb.append(input("Full Name", "name", "text", v)).append(input("Roll Number", "roll", "text", v));
        sb.append("<label>Branch<select name='branch'>");
        for (String b : new String[]{"CSE", "IT", "ECE", "EEE", "ME", "CE"})
            sb.append("<option").append(b.equals(v.get("branch")) ? " selected" : "").append(">").append(b).append("</option>");
        sb.append("</select></label><label>Year<select name='year'>");
        for (String y : new String[]{"1st", "2nd", "3rd", "4th"})
            sb.append("<option").append(y.equals(v.get("year")) ? " selected" : "").append(">").append(y).append("</option>");
        sb.append("</select></label>");
        sb.append(input("CGPA (0 - 10)", "cgpa", "number' step='0.01' min='0' max='10", v));
        sb.append("<div class='form-actions'><button class='btn primary'>Save</button>"
                + "<a class='btn' href='/'>Cancel</a></div></form>");
        return sb.toString();
    }

    static String input(String label, String name, String type, Map<String, String> v) {
        return "<label>" + label + "<input type='" + type + "' name='" + name + "' required value='"
                + esc(v.getOrDefault(name, "")) + "'></label>";
    }

    // ---------- Utility ----------
    static String validate(Map<String, String> f) {
        if (clean(f.getOrDefault("name", "")).isEmpty()) return "Name is required.";
        if (clean(f.getOrDefault("roll", "")).isEmpty()) return "Roll number is required.";
        try {
            double c = Double.parseDouble(f.getOrDefault("cgpa", ""));
            if (c < 0 || c > 10) return "CGPA must be between 0 and 10.";
        } catch (NumberFormatException e) { return "CGPA must be a number."; }
        for (Student s : students)
            if (s.roll.equalsIgnoreCase(clean(f.get("roll"))) && !String.valueOf(s.id).equals(f.get("id")))
                return "A student with this roll number already exists.";
        return null;
    }

    static Student find(String id) {
        for (Student s : students) if (String.valueOf(s.id).equals(id)) return s;
        return null;
    }

    static String clean(String s) { return s == null ? "" : s.replaceAll("[\\t\\r\\n]", " ").trim(); }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    static Map<String, String> query(HttpExchange ex) { return parse(ex.getRequestURI().getRawQuery()); }

    static Map<String, String> form(HttpExchange ex) throws IOException {
        return parse(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    static Map<String, String> parse(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split("&")) {
            String[] kv = pair.split("=", 2);
            map.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
        }
        return map;
    }

    static void send(HttpExchange ex, int code, String html) throws IOException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }

    static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().set("Location", to);
        ex.sendResponseHeaders(303, -1);
        ex.close();
    }

    // ---------- Persistence ----------
    static void loadData() throws IOException {
        if (!Files.exists(DATA_FILE)) return;
        for (String line : Files.readAllLines(DATA_FILE, StandardCharsets.UTF_8)) {
            String[] p = line.split("\t");
            if (p.length < 6) continue;
            Student s = new Student(Integer.parseInt(p[0]), p[1], p[2], p[3], p[4], Double.parseDouble(p[5]));
            students.add(s);
            nextId = Math.max(nextId, s.id + 1);
        }
    }

    static void saveData() throws IOException {
        List<String> lines = new ArrayList<>();
        for (Student s : students)
            lines.add(s.id + "\t" + s.name + "\t" + s.roll + "\t" + s.branch + "\t" + s.year + "\t" + s.cgpa);
        Files.write(DATA_FILE, lines, StandardCharsets.UTF_8);
    }
}
