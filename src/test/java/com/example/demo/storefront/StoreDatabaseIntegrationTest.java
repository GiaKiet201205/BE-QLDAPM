package com.example.demo.storefront;

import com.example.demo.exception.ApiException;
import com.example.demo.security.JwtUtil;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.example.demo.storefront.StoreDtos.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named="GK_STORE_DB_TEST",matches="true")
class StoreDatabaseIntegrationTest {
 @Autowired com.example.demo.service.ClassManagementService classService;
 @Autowired com.example.demo.payment.PaymentLedger ledger;
 @Autowired StoreService store;@Autowired JdbcTemplate db;@Autowired MockMvc http;@Autowired JwtUtil jwt;
 String a,b,admin,course,cl;
 Authentication actor(String name,String role){return new UsernamePasswordAuthenticationToken(name,null,List.of(new SimpleGrantedAuthority("ROLE_"+role)));}
 Authentication a(){return actor(a,"USER");} Authentication b(){return actor(b,"USER");}
 Profile profile(){return new Profile("Học viên thử nghiệm","contact@example.invalid","0901234567");}
 Checkout checkout(String key){return new Checkout(key,List.of(new CartRow(course,cl)),profile());}
 @BeforeEach void setup(){String suffix=UUID.randomUUID().toString().substring(0,8);a="store_a_"+suffix;b="store_b_"+suffix;admin="store_staff_"+suffix;course="store_course_"+suffix;cl="store_class_"+suffix;
  for(String name:List.of(a,b,admin))db.update("INSERT INTO users(username,email,password_hash,role_id,status) VALUES (?,?,?,?,'ACTIVE')",name,name+"@example.invalid","test-credential-stamp",name.equals(admin)?"ADMIN":"USER");
  db.update("INSERT INTO courses(course_id,name,status,price,category) VALUES (?,'Integration course','ACTIVE',1234567,'TOEIC')",course);
  db.update("INSERT INTO classes(class_id,course_id,class_code,name,start_date,end_date,status,storefront_open,capacity,location,schedule_label) VALUES (?,?,?,'Integration class',?,?,'READY',true,2,'Test campus','Test schedule')",cl,course,cl,LocalDate.now().plusDays(7),LocalDate.now().plusDays(70));
 }
 @Test void myEnrollmentsIncludeRunningClassNameAndTargetsWithoutExposingOtherStudents(){
  String student="mine-"+UUID.randomUUID().toString().substring(0,8);
  String classId="running-"+UUID.randomUUID().toString().substring(0,8);
  db.update("INSERT INTO students(student_id,student_code,full_name,status,username) VALUES (?,?,?,'Active',?)",
      student,student,"Linked enrollment student",a);
  db.update("INSERT INTO classes(class_id,course_id,class_code,name,start_date,end_date,status,storefront_open,capacity,location,schedule_label) VALUES (?,?,?,'TOEIC Foundation 650',?,?,'RUNNING',false,18,'Campus','Morning')",
      classId,course,"TOEIC-650-MOR-01",LocalDate.now().minusDays(12),LocalDate.now().plusDays(45));
  db.update("INSERT INTO class_students(class_student_id,class_id,student_id,status) VALUES (?,?,?,'ACTIVE')",
      "member-"+UUID.randomUUID(),classId,student);
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)",
      "target-"+UUID.randomUUID(),classId,"LR_TOTAL",650);
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)",
      "target-"+UUID.randomUUID(),classId,"SW_TOTAL",180);
  var mine=store.enrollments(a());
  assertEquals(1,mine.size());
  assertEquals("TOEIC Foundation 650",mine.get(0).className());
  assertEquals("RUNNING",mine.get(0).classStatus());
  assertEquals(650,mine.get(0).requiredTargets().get("LR_TOTAL").intValue());
  assertEquals(180,mine.get(0).requiredTargets().get("SW_TOTAL").intValue());
  assertTrue(store.enrollments(b()).isEmpty());
 }
 @Test void structuredWarningsPreserveConsentForUserAndAdmin(){
  String student="store_student_"+UUID.randomUUID().toString().substring(0,8);
  String currentClass="store_running_"+UUID.randomUUID().toString().substring(0,8);
  db.update("INSERT INTO students(student_id,student_code,full_name,status,username) VALUES (?,?,?,'Active',?)",student,student,"Student with TOEIC target",a);
  db.update("INSERT INTO classes(class_id,course_id,class_code,name,start_date,end_date,status,storefront_open,capacity,location,schedule_label) VALUES (?,?,?,'TOEIC 950+',?,?,'RUNNING',false,10,'Test campus','Existing schedule')",
          currentClass,course,currentClass,LocalDate.now().minusDays(4),LocalDate.now().plusDays(90));
  db.update("INSERT INTO class_students(class_student_id,class_id,student_id,status) VALUES (?,?,?,'ACTIVE')","member-"+UUID.randomUUID(),currentClass,student);
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)","target-"+UUID.randomUUID(),currentClass,"LR_TOTAL",950);
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)","target-"+UUID.randomUUID(),cl,"LR_TOTAL",650);

  var details=store.enrollmentWarnings(a(),List.of(new CartRow(course,cl)));
  assertEquals(1,details.size());
  ProgramWarning warning=details.get(0);
  assertEquals(course,warning.programId());
  assertEquals(currentClass,warning.currentClassCode());
  assertEquals(950,warning.currentTargets().get("LR_TOTAL").intValue());
  assertEquals(650,warning.newTargets().get("LR_TOTAL").intValue());
  assertEquals(List.of(warning.acknowledgement()),StoreEnrollmentGuard.sameProgramWarnings(db,student,cl));
  assertThrows(ApiException.class,()->store.checkout(a(),checkout("warning-not-acknowledged")));
  var order=store.checkout(a(),new Checkout("warning-acknowledged",List.of(new CartRow(course,cl)),profile(),List.of(warning.acknowledgement())));
  assertEquals(1,store.adminEnrollmentWarnings(actor(admin,"ADMIN"),order.id()).size());
  assertThrows(ApiException.class,()->store.confirm(actor(admin,"ADMIN"),order.id(),new Confirm(LocalDate.now().plusDays(7),"manual",false)));
  assertEquals("CONFIRMED",store.confirm(actor(admin,"ADMIN"),order.id(),new Confirm(LocalDate.now().plusDays(7),"manual",false,List.of(warning.acknowledgement()))).status());
 }
 @Test void deferredRegistrationDoesNotExpireOrReserveSeatsAndRequiresAdminApproval(){
  db.update("UPDATE classes SET capacity=1 WHERE class_id=?",cl);
  var later=store.checkout(a(),new Checkout("deferred",List.of(new CartRow(course,cl)),profile(),List.of(),true));
  assertTrue(later.deferredPayment());
  assertEquals(1,store.catalog(false).classes().stream().filter(x->x.id().equals(cl)).findFirst().orElseThrow().seats());
  db.update("UPDATE storefront_orders SET reservation_expires_at=CURRENT_TIMESTAMP-interval '1 day' WHERE order_id=?",later.id());
  assertFalse(ledger.expiredRegistrations().contains(later.id()));
  ledger.expireRegistration(later.id());
  assertEquals("PENDING",store.orders(a()).get(0).status());
  assertThrows(ApiException.class,()->ledger.prepare(a,later.id(),"VNPAY"));
  var upfront=store.checkout(b(),checkout("upfront"));
  assertThrows(ApiException.class,()->store.confirm(actor(admin,"ADMIN"),later.id(),new Confirm(LocalDate.now().plusDays(7),"Review deferred",false)));
  store.cancel(b(),upfront.id());
  assertEquals("CONFIRMED",store.confirm(actor(admin,"ADMIN"),later.id(),new Confirm(LocalDate.now().plusDays(7),"Review deferred",false)).status());
 }
 @Test void confirmedExtraClassPreservesExistingPersonalTarget(){
  String student="target-"+UUID.randomUUID().toString().substring(0,8);
  db.update("INSERT INTO students(student_id,student_code,full_name,status,username) VALUES (?,?,?,'Active',?)",student,student,"Existing TOEIC learner",a);
  db.update("INSERT INTO student_targets(student_target_id,student_id,course_id,target_type,target_value) VALUES (?,?,?,?,?)","target-"+UUID.randomUUID(),student,course,"LR_TOTAL",950);
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)","target-"+UUID.randomUUID(),cl,"LR_TOTAL",800);
  var order=store.checkout(a(),checkout("same-program-target-unchanged"));
  assertEquals("CONFIRMED",store.confirm(actor(admin,"ADMIN"),order.id(),new Confirm(LocalDate.now().plusDays(7),"Check personal target",false)).status());
  assertEquals(950,db.queryForObject("SELECT target_value FROM student_targets WHERE student_id=? AND course_id=? AND target_type='LR_TOTAL'",BigDecimal.class,student,course).intValue());
 }
 @Test void existingStudentWithoutPersonalTargetCanRegisterChosenClassTarget(){
  String student="choice-"+UUID.randomUUID().toString().substring(0,8);
  db.update("INSERT INTO students(student_id,student_code,full_name,status,username) VALUES (?,?,?,'Active',?)",student,student,"Learner choosing a TOEIC goal",a);
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)",
      "required-"+UUID.randomUUID(),cl,"LR_TOTAL",900);
  var order=store.checkout(a(),checkout("learner-with-no-personal-target"));
  assertEquals("PENDING",order.status());
  assertEquals("CONFIRMED",store.confirm(actor(admin,"ADMIN"),order.id(),new Confirm(LocalDate.now().plusDays(7),"Learner's selected goal",false)).status());
  assertEquals(0,db.queryForObject("SELECT count(*) FROM student_targets WHERE student_id=?",Integer.class,student));
  assertEquals(1,db.queryForObject("SELECT count(*) FROM class_students WHERE student_id=? AND class_id=? AND status='ACTIVE'",Integer.class,student,cl));
 }
 @Test void existingStudentTargetsAreNeverSilentlyRaised(){
  String student="target-"+UUID.randomUUID().toString().substring(0,8);
  db.update("INSERT INTO students(student_id,student_code,full_name,status,username) VALUES (?,?,?,'Active',?)",student,student,"Existing student",a);
  db.update("INSERT INTO student_targets(student_target_id,student_id,course_id,target_type,target_value) VALUES (?,?,?,?,?)","target-"+UUID.randomUUID(),student,course,"LR_TOTAL",650);
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)","target-"+UUID.randomUUID(),cl,"LR_TOTAL",900);
  var order=store.checkout(a(),checkout("no-auto-target-upgrade"));
  assertEquals("CONFIRMED",store.confirm(actor(admin,"ADMIN"),order.id(),
      new Confirm(LocalDate.now().plusDays(7),"Learner chose higher class target",false)).status());
  assertEquals(650,db.queryForObject("SELECT target_value FROM student_targets WHERE student_id=? AND course_id=? AND target_type='LR_TOTAL'",BigDecimal.class,student,course).intValue());
 }
 @Test void adminOrderPaginationIncludesOlderOrdersAndServerSideFilters(){
  for(int i=0;i<4;i++){
   String name="paging_"+UUID.randomUUID().toString().substring(0,8);
   db.update("INSERT INTO storefront_orders(order_id,username,request_key,request_hash,amount,payment_status,status) VALUES (?,?,?,?,?,'UNPAID','PENDING')",name,a,name,name,BigDecimal.valueOf(1000));
  }
  var first=store.adminOrderPage(0,2,"all");
  assertEquals(2,first.items().size());
  assertTrue(first.total()>=4);
  assertNotEquals(first.items().get(0).id(),store.adminOrderPage(1,2,"all").items().get(0).id());
  assertEquals(0,store.adminOrderPage(0,20,"debt").items().size());
  assertThrows(ApiException.class,()->store.adminOrderPage(0,200,"all"));
 }
 @Test void catalogReadsCurrentDatabaseAndRespectsPublication(){
  assertTrue(store.catalog(false).courses().stream().anyMatch(c->c.id().equals(course)&&c.price().compareTo(new BigDecimal("1234567"))==0));
  db.update("UPDATE courses SET name='Updated in database',price=777 WHERE course_id=?",course);
  assertTrue(store.catalog(false).courses().stream().anyMatch(c->c.id().equals(course)&&c.title().equals("Updated in database")&&c.price().intValue()==777));
  db.update("UPDATE courses SET published=false WHERE course_id=?",course);
  assertFalse(store.catalog(false).courses().stream().anyMatch(c->c.id().equals(course)));assertFalse(store.catalog(false).classes().stream().anyMatch(c->c.id().equals(cl)));
 }
 @Test void cartPersistsPerAccountAndRejectsMismatchedCourse(){
  store.mergeCart(a(),List.of(new CartRow(course,cl)));assertEquals(1,store.cart(a()).size());assertTrue(store.cart(b()).isEmpty());
  assertThrows(ApiException.class,()->store.mergeCart(a(),List.of(new CartRow("other",cl))));assertEquals(1,store.cart(a()).size());
 }
 @Test void checkoutUsesServerPriceIsIdempotentAndCopiesLinkedStudent(){
  store.mergeCart(a(),List.of(new CartRow(course,cl)));var order=store.checkout(a(),checkout("same-key"));
  assertEquals("PENDING",order.status());assertEquals(1234567,order.amount().intValue());assertEquals(order.id(),store.checkout(a(),checkout("same-key")).id());
  assertEquals(1,store.orders(a()).size());assertTrue(store.cart(a()).isEmpty());assertTrue(store.orders(b()).isEmpty());
  assertEquals(0,db.queryForObject("SELECT count(*) FROM students WHERE username=?",Integer.class,a));
  assertEquals(0,db.queryForObject("SELECT count(*) FROM class_students WHERE class_id=?",Integer.class,cl));
  var updated=store.profile(a(),new Profile("Tên mới","updated@example.invalid","0909999999"));assertEquals(a+"@example.invalid",updated.email());assertEquals("updated@example.invalid",updated.contactEmail());
  assertEquals("Tên mới",db.queryForObject("SELECT display_name FROM users WHERE username=?",String.class,a));
 }
 @Test void fullClassAndCancellationRespectReservationsAndOwnership(){
  db.update("UPDATE classes SET capacity=1 WHERE class_id=?",cl);var first=store.checkout(a(),checkout("first"));
  assertThrows(ApiException.class,()->store.checkout(b(),checkout("second")));assertTrue(store.orders(b()).isEmpty());
  assertThrows(ApiException.class,()->store.cancel(b(),first.id()));store.cancel(a(),first.id());
  assertEquals("PENDING",store.checkout(b(),checkout("second")).status());
 }
 @Test void confirmAddsRosterExactlyOnceAndConvertsPendingReservation(){
  var order=store.checkout(a(),checkout("confirm"));store.confirm(actor(admin,"ADMIN"),order.id(),new Confirm(LocalDate.now().plusDays(7),"Test deferred tuition",false));store.confirm(actor(admin,"ADMIN"),order.id());
  assertEquals("CONFIRMED",store.orders(a()).get(0).status());
  assertEquals(1,store.enrollments(a()).size());assertTrue(store.enrollments(b()).isEmpty());
  assertEquals(1,db.queryForObject("SELECT count(*) FROM class_students WHERE class_id=? AND status='ACTIVE'",Integer.class,cl));
  assertEquals(1,store.catalog(false).classes().stream().filter(c->c.id().equals(cl)).findFirst().orElseThrow().seats());
 }
 @Test void derivesTargetsAndRecordsManualTuition(){
  db.update("INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target) VALUES (?,?,?,?)","req-"+UUID.randomUUID(),cl,"LR_TOTAL",650);
  var order=store.checkout(a(),checkout("targets"));
  assertEquals(0,db.queryForObject("SELECT count(*) FROM students WHERE username=?",Integer.class,a));
  order=store.confirm(actor(admin,"ADMIN"),order.id(),new Confirm(LocalDate.now().plusDays(7),"Pay at campus",false));
  assertEquals("CONFIRMED",order.status());assertEquals("UNPAID",order.paymentStatus());
  assertEquals(0,db.queryForObject("SELECT count(*) FROM student_targets t JOIN students s ON s.student_id=t.student_id WHERE s.username=?",Integer.class,a));
  var paid=store.receiveManual(actor(admin,"ADMIN"),order.id(),new ManualReceipt("CASH","receipt-"+UUID.randomUUID(),order.amount()));
  assertEquals("PAID",paid.paymentStatus());assertEquals("CASH",paid.paymentMethod());assertEquals(1,store.enrollments(a()).size());
 }
 @Test void cancelledCheckoutDoesNotCreateStudent(){
  var o=store.checkout(a(),checkout("cancel-no-student"));store.cancel(a(),o.id());
  assertEquals(0,db.queryForObject("SELECT count(*) FROM students WHERE username=?",Integer.class,a));
 }
 @Test void apiProtectsRolesValidatesConsentAndDoesNotAcceptBrowserPrice()throws Exception{
  String token=jwt.generateToken(a,"USER","test-credential-stamp");
  http.perform(get("/api/store/catalog")).andExpect(status().isOk());
  String adminToken=jwt.generateToken(admin,"ADMIN","test-credential-stamp");
  http.perform(get("/api/store/admin/catalog").header("Authorization","Bearer "+adminToken)).andExpect(status().isOk());
  http.perform(get("/api/store/me/orders").header("Authorization","Bearer "+adminToken)).andExpect(status().isForbidden());
  http.perform(get("/api/store/me/orders")).andExpect(status().isUnauthorized());
  http.perform(get("/api/store/admin/catalog").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
  http.perform(post("/api/store/consultations").contentType("application/json").content("{\"email\":\"test@example.invalid\",\"consent\":false}")).andExpect(status().isBadRequest());
  http.perform(post("/api/store/me/orders").header("Authorization","Bearer "+token).contentType("application/json").content("{\"requestKey\":\"api-key\",\"amount\":1,\"items\":[{\"courseId\":\""+course+"\",\"classId\":\""+cl+"\"}],\"profile\":{\"fullName\":\"Test Student\",\"email\":\"test@example.invalid\",\"phone\":\"0901234567\"}}")).andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(1234567));
 }
 @Test void courseAndOpeningEditsImmediatelyChangePublicData(){
  var edit=new CourseEdit("Khóa tạo từ quản lý","MOS","Cơ bản",8,16,"MOS",new BigDecimal("500000"),"/images/mos.jpg","Không yêu cầu", "Mô tả mới",List.of("Thực hành"),List.of("Nội dung"),true,true);
  String created=store.createCourse(edit);assertTrue(store.catalog(false).courses().stream().anyMatch(c->c.id().equals(created)&&c.price().intValue()==500000));
  store.editOpening(cl,new OpeningEdit(false,2,"Trực tuyến","Zoom","Thứ 2, 4"));
  assertFalse(store.catalog(false).classes().stream().anyMatch(c->c.id().equals(cl)));
  assertThrows(ApiException.class,()->store.editOpening(cl,new OpeningEdit(true,2,"Trực tuyến","", "")));
 }
 @Test void pendingWebsiteReservationPreventsManualRosterOverbooking(){
  db.update("UPDATE classes SET capacity=1 WHERE class_id=?",cl);store.checkout(a(),checkout("reserved"));
  String student="manual-"+UUID.randomUUID();db.update("INSERT INTO students(student_id,student_code,full_name,status,username) VALUES (?,?,?,'Active',?)",student,student.substring(0,26),"Another student",b);
  assertThrows(ApiException.class,()->classService.addStudents(cl,new com.example.demo.dto.ClassDtos.AddStudentsRequest(List.of(student)),actor(admin,"ADMIN")));
 }
 @Test void staffCanRejectPendingRegistrationAndReleaseSeat(){
  db.update("UPDATE classes SET capacity=1 WHERE class_id=?",cl);var first=store.checkout(a(),checkout("reject"));
  store.reject(first.id());assertEquals("CANCELLED",store.orders(a()).get(0).status());assertEquals("PENDING",store.checkout(b(),checkout("after-reject")).status());
 }
 @Test void duplicateAndUnavailableClassesCannotCreateExtraOrders(){
  var first=store.checkout(a(),checkout("first"));assertThrows(ApiException.class,()->store.checkout(a(),checkout("different-key")));assertEquals(1,store.orders(a()).size());
  db.update("UPDATE classes SET storefront_open=false WHERE class_id=?",cl);assertThrows(ApiException.class,()->store.checkout(b(),checkout("closed")));assertTrue(store.orders(b()).isEmpty());
 }
}
