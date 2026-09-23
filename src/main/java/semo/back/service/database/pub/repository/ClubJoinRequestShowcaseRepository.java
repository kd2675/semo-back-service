package semo.back.service.database.pub.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.ClubJoinRequestShowcase;

public interface ClubJoinRequestShowcaseRepository
        extends JpaRepository<ClubJoinRequestShowcase, Long> {}
