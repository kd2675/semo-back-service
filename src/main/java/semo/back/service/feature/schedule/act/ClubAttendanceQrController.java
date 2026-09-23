package semo.back.service.feature.schedule.act;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import auth.common.core.context.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.schedule.biz.ClubAttendanceQrService;
import semo.back.service.feature.schedule.vo.AttendanceQrDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RestController
@RequirePrincipalRole
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}/schedule/events/{eventId}/attendance/qr")
public class ClubAttendanceQrController {
    private final ClubAttendanceQrService service;

    @ModelAttribute
    public void noStore(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping
    public ResponseDataDTO<AttendanceQrDtos.Session> status(
            @PathVariable Long clubId, @PathVariable Long eventId, UserContext user) {
        return ResponseDataDTO.of(service.status(clubId, eventId, key(user)), "QR 상태를 조회했습니다.");
    }

    @PostMapping
    public ResponseDataDTO<AttendanceQrDtos.Session> issue(
            @PathVariable Long clubId, @PathVariable Long eventId, UserContext user) {
        return ResponseDataDTO.of(service.issue(clubId, eventId, key(user)), "QR을 발급했습니다.");
    }

    @DeleteMapping
    public ResponseDataDTO<Boolean> revoke(
            @PathVariable Long clubId, @PathVariable Long eventId, UserContext user) {
        service.revoke(clubId, eventId, key(user));

        return ResponseDataDTO.of(true, "QR을 종료했습니다.");
    }

    @PostMapping("/preview")
    public ResponseDataDTO<AttendanceQrDtos.CheckIn> preview(
            @PathVariable Long clubId,
            @PathVariable Long eventId,
            UserContext user,
            @Valid @RequestBody AttendanceQrDtos.TokenRequest request) {
        return ResponseDataDTO.of(
                service.preview(clubId, eventId, key(user), request), "출석 확인 정보를 조회했습니다.");
    }

    @PostMapping("/check-in")
    public ResponseDataDTO<AttendanceQrDtos.CheckIn> checkIn(
            @PathVariable Long clubId,
            @PathVariable Long eventId,
            UserContext user,
            @Valid @RequestBody AttendanceQrDtos.TokenRequest request) {
        return ResponseDataDTO.of(
                service.checkIn(clubId, eventId, key(user), request), "본인 출석을 확인했습니다.");
    }

    private String key(UserContext u) {
        if (u == null || u.getUserKey() == null) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return u.getUserKey();
    }
}
