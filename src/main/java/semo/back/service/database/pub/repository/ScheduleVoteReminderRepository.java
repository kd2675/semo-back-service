package semo.back.service.database.pub.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.ScheduleVoteReminder;

public interface ScheduleVoteReminderRepository extends JpaRepository<ScheduleVoteReminder, Long> {}
