package com.example.demo.storefront;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.example.demo.storefront.StoreDtos.CartMerge;
import com.example.demo.storefront.StoreDtos.CartRow;
import com.example.demo.storefront.StoreDtos.Catalog;
import com.example.demo.storefront.StoreDtos.Checkout;
import com.example.demo.storefront.StoreDtos.Confirm;
import com.example.demo.storefront.StoreDtos.Consultation;
import com.example.demo.storefront.StoreDtos.CourseEdit;
import com.example.demo.storefront.StoreDtos.Enrollment;
import com.example.demo.storefront.StoreDtos.ManualReceipt;
import com.example.demo.storefront.StoreDtos.OpeningEdit;
import com.example.demo.storefront.StoreDtos.Order;
import com.example.demo.storefront.StoreDtos.ProgramWarning;
import com.example.demo.storefront.StoreDtos.Profile;

import java.util.*;
import static com.example.demo.storefront.StoreDtos.*;

@RestController
@RequestMapping("/api/store")
@RequiredArgsConstructor
public class StoreController {
 private final StoreService store;
 @PostMapping("/me/enrollment-warnings")
    public List<ProgramWarning> enrollmentWarnings(
        Authentication actor,
        @Valid @RequestBody CartMerge body
    ) {
        return store.enrollmentWarnings(
            actor,
            body.items()
        );
    }
 @GetMapping("/catalog") public Catalog catalog(){return store.catalog(false);}
 @PostMapping("/consultations") public Map<String,String> consultation(@Valid @RequestBody Consultation body){return Map.of("id",store.consultation(body));}
 @PutMapping("/me/profile") public Object profile(Authentication actor,@Valid @RequestBody Profile body){return store.profile(actor,body);}
 @GetMapping("/me/cart") public List<CartRow> cart(Authentication actor){return store.cart(actor);}
 @PostMapping("/me/cart") public List<CartRow> mergeCart(Authentication actor,@Valid @RequestBody CartMerge body){return store.mergeCart(actor,body.items());}
 @DeleteMapping("/me/cart/{courseId}") public List<CartRow> removeCart(Authentication actor,@PathVariable String courseId){return store.removeCart(actor,courseId);}
 @GetMapping("/me/enrollments") public List<Enrollment> enrollments(Authentication actor){return store.enrollments(actor);}
 @GetMapping("/me/orders") public List<Order> orders(Authentication actor){return store.orders(actor);}
 @PostMapping("/me/orders") public Order checkout(Authentication actor,@Valid @RequestBody Checkout body){return store.checkout(actor,body);}
 @PostMapping("/me/orders/{orderId}/cancel") public Order cancel(Authentication actor,@PathVariable String orderId){return store.cancel(actor,orderId);}
 @GetMapping("/admin/catalog") public Catalog adminCatalog(){return store.catalog(true);}
 @PostMapping("/admin/courses") public Object createCourse(@Valid @RequestBody CourseEdit body){return Map.of("id",store.createCourse(body));}
 @PutMapping("/admin/courses/{courseId}") public void editCourse(@PathVariable String courseId,@Valid @RequestBody CourseEdit body){store.editCourse(courseId,body);}
 @PutMapping("/admin/classes/{classId}") public void editOpening(@PathVariable String classId,@Valid @RequestBody OpeningEdit body){store.editOpening(classId,body);}
 @GetMapping("/admin/users") public Object studentAccounts(Authentication actor){return store.studentAccounts(actor);}
 public record UserStatus(@jakarta.validation.constraints.NotBlank String status){}
 @PatchMapping("/admin/users/{username}/status") public void userStatus(Authentication actor,@PathVariable String username,@Valid @RequestBody UserStatus body){store.setStudentAccountStatus(actor,username,body.status());}
 @GetMapping("/admin/orders") public OrderPage adminOrders(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="50") int size,@RequestParam(defaultValue="all") String filter){return store.adminOrderPage(page,size,filter);}
 @PostMapping("/admin/orders/{orderId}/confirm") public Order confirm(Authentication actor,@PathVariable String orderId,@Valid @RequestBody(required=false) Confirm body){return store.confirm(actor,orderId,body);}
 @PostMapping("/admin/orders/{orderId}/receive") public Order receive(Authentication actor,@PathVariable String orderId,@Valid @RequestBody ManualReceipt body){return store.receiveManual(actor,orderId,body);}
 @PostMapping("/admin/orders/{orderId}/reject") public Order reject(@PathVariable String orderId){return store.reject(orderId);}
 @GetMapping("/admin/orders/{orderId}/warnings")
 public List<ProgramWarning> adminEnrollmentWarnings(
     Authentication actor,
     @PathVariable String orderId
 ) {
     return store.adminEnrollmentWarnings(
         actor,
         orderId
     );
 }
 @GetMapping("/admin/consultations") public Object consultations(){return store.consultations();}
}
