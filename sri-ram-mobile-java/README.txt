Sri Ram Mobile - Java (Spring Boot) website

NEEDS: Java 17 or newer, and Maven.

RUN (Windows Command Prompt)
  set ADMIN_EMAIL=you@example.com
  set ADMIN_PASSWORD=choose-a-strong-password
  mvn spring-boot:run

RUN (Linux / Mac)
  ADMIN_EMAIL=you@example.com ADMIN_PASSWORD='choose-a-strong-password' mvn spring-boot:run

ADMIN LOGIN (set in application.properties; ADMIN_EMAIL / ADMIN_PASSWORD override it)
  sriramsrm1993@gmail.co / sriramsrm1993
  Change the password with 'Forgot password' or before going live.

Shop:  http://localhost:8080
Admin: http://localhost:8080/admin.html

FOLDERS
  src/main/java/com/sriram     backend
  src/main/resources/static    web pages
  data/                        created on first run: database and uploads. BACK IT UP.

GOING LIVE
  Build: mvn package     Run: java -jar target/sri-ram-mobile.jar
  Use a host that runs Java and keeps files on disk. Netlify and GitHub Pages cannot run this.
  Use https, and set COOKIE_SECURE=true and BASE_URL=https://your-domain
  For "Forgot password" email set MAIL_HOST, MAIL_PORT, MAIL_USERNAME, MAIL_PASSWORD, MAIL_FROM.
  Without MAIL_HOST the reset link is only printed in the server console.
