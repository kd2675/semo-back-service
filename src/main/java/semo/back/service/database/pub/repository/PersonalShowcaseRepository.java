package semo.back.service.database.pub.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.PersonalShowcase;

public interface PersonalShowcaseRepository extends JpaRepository<PersonalShowcase, Long> { }
