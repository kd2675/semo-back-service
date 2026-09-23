package semo.back.service.feature.course.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.course.biz.ClubCourseService;
import semo.back.service.feature.course.biz.ClubCourseService.Mode;
import semo.back.service.feature.course.vo.CourseDtos.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubCourseController {
    private final ClubCourseService service;

    @GetMapping("/more/courses")
    public ResponseDataDTO<Home> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String scope,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), Mode.USER, scope, status, query, page),
                "요청을 처리했습니다.");
    }

    @GetMapping("/more/courses/{id}")
    public ResponseDataDTO<Detail> userDetail(
            @PathVariable Long clubId, UserContext user, @PathVariable Long id) {
        return ResponseDataDTO.of(service.detail(clubId, key(user), id, Mode.USER), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/courses")
    public ResponseDataDTO<Home> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String scope,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), Mode.ADMIN, scope, status, query, page),
                "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/courses/{id}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId, UserContext user, @PathVariable Long id) {
        return ResponseDataDTO.of(service.detail(clubId, key(user), id, Mode.ADMIN), "요청을 처리했습니다.");
    }

    @PutMapping("/admin/more/courses/{id}")
    public ResponseDataDTO<Saved> adminSave(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody CohortInput input) {
        return ResponseDataDTO.of(
                service.saveCohort(clubId, key(user), id, Mode.ADMIN, input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/courses/{id}/actions/{action}")
    public ResponseDataDTO<Saved> adminAction(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody Command input) {
        return ResponseDataDTO.of(
                service.courseAction(clubId, key(user), id, Mode.ADMIN, action, input),
                "요청을 처리했습니다.");
    }

    @GetMapping("/more/courses/teaching")
    public ResponseDataDTO<Home> teachingList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String scope,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), Mode.TEACHING, scope, status, query, page),
                "요청을 처리했습니다.");
    }

    @GetMapping("/more/courses/teaching/{id}")
    public ResponseDataDTO<Detail> teachingDetail(
            @PathVariable Long clubId, UserContext user, @PathVariable Long id) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), id, Mode.TEACHING), "요청을 처리했습니다.");
    }

    @PutMapping("/more/courses/teaching/{id}")
    public ResponseDataDTO<Saved> teachingSave(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody CohortInput input) {
        return ResponseDataDTO.of(
                service.saveCohort(clubId, key(user), id, Mode.TEACHING, input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/courses/teaching/{id}/actions/{action}")
    public ResponseDataDTO<Saved> teachingAction(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody Command input) {
        return ResponseDataDTO.of(
                service.courseAction(clubId, key(user), id, Mode.TEACHING, action, input),
                "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/courses")
    public ResponseDataDTO<Saved> create(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody CohortInput input) {
        return ResponseDataDTO.of(
                service.saveCohort(clubId, key(user), null, Mode.ADMIN, input), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/courses/instructor-candidates")
    public ResponseDataDTO<Page<Member>> candidates(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.candidates(clubId, key(user), query, page), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/courses/{id}/instructors")
    public ResponseDataDTO<Saved> assign(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody InstructorInput input) {
        return ResponseDataDTO.of(service.assign(clubId, key(user), id, input), "요청을 처리했습니다.");
    }

    @PutMapping("/more/courses/teaching/{id}/instructor-profile")
    public ResponseDataDTO<Saved> instructorProfile(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody InstructorProfileInput input) {
        return ResponseDataDTO.of(
                service.instructorProfile(clubId, key(user), id, Mode.TEACHING, input),
                "강사 소개를 저장했습니다.");
    }

    @PutMapping("/admin/more/courses/{id}/instructor-profile")
    public ResponseDataDTO<Saved> adminInstructorProfile(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody InstructorProfileInput input) {
        return ResponseDataDTO.of(
                service.instructorProfile(clubId, key(user), id, Mode.ADMIN, input),
                "강사 소개를 저장했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
