package semo.back.service.database.pub.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.ScheduleAttendanceQr;

public interface ScheduleAttendanceQrRepository extends JpaRepository<ScheduleAttendanceQr, Long> {}
