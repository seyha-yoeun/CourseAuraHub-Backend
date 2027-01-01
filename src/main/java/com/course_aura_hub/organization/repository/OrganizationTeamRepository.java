package com.course_aura_hub.organization.repository;

import com.course_aura_hub.organization.dto.OrganizationTeamDtos.Team;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Every query takes the organization id, so a team id from another organization finds nothing. */
@Repository
@RequiredArgsConstructor
public class OrganizationTeamRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public List<Team> findAll(Integer organizationId) {
        Map<Integer, Team> teams = new LinkedHashMap<>();
        jdbc.query("""
                select t.id, t.name, tm.user_id
                from organization_teams t
                left join organization_team_members tm on tm.team_id = t.id
                where t.organization_id = :organizationId
                order by lower(t.name), t.id, tm.added_at, tm.user_id
                """, Map.of("organizationId", organizationId), rs -> {
            Team team = teams.get(rs.getInt("id"));
            if (team == null) {
                team = new Team(rs.getInt("id"), rs.getString("name"), new ArrayList<>());
                teams.put(team.id(), team);
            }
            UUID userId = rs.getObject("user_id", UUID.class);
            if (userId != null) {
                team.memberIds().add(userId);
            }
        });
        return List.copyOf(teams.values());
    }

    public boolean exists(Integer organizationId, Integer teamId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from organization_teams where id = :teamId and organization_id = :organizationId)
                """, team(organizationId, teamId), Boolean.class));
    }

    /** @param exceptTeamId the team being renamed, or 0 for a new one */
    public boolean nameTaken(Integer organizationId, String name, Integer exceptTeamId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from organization_teams
                               where organization_id = :organizationId and lower(name) = lower(:name) and id <> :teamId)
                """, team(organizationId, exceptTeamId).addValue("name", name), Boolean.class));
    }

    public Integer insert(Integer organizationId, String name) {
        return jdbc.queryForObject("insert into organization_teams (organization_id, name) values (:organizationId, :name) returning id",
                new MapSqlParameterSource("organizationId", organizationId).addValue("name", name), Integer.class);
    }

    public int rename(Integer organizationId, Integer teamId, String name) {
        return jdbc.update("update organization_teams set name = :name where id = :teamId and organization_id = :organizationId",
                team(organizationId, teamId).addValue("name", name));
    }

    public int delete(Integer organizationId, Integer teamId) {
        return jdbc.update("delete from organization_teams where id = :teamId and organization_id = :organizationId",
                team(organizationId, teamId));
    }

    public List<UUID> memberIds(Integer organizationId, Integer teamId) {
        return jdbc.queryForList("""
                select user_id from organization_team_members
                where team_id = :teamId and organization_id = :organizationId order by user_id
                """, team(organizationId, teamId), UUID.class);
    }

    /** People who stay keep the date they were added. */
    public void removeOthers(Integer organizationId, Integer teamId, Collection<UUID> keep) {
        String others = keep.isEmpty() ? "" : " and user_id not in (:keep)";
        jdbc.update("delete from organization_team_members where team_id = :teamId and organization_id = :organizationId" + others,
                team(organizationId, teamId).addValue("keep", keep));
    }

    public void addMembers(Integer organizationId, Integer teamId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        jdbc.update("""
                insert into organization_team_members (team_id, organization_id, user_id)
                select :teamId, m.organization_id, m.user_id from organization_members m
                where m.organization_id = :organizationId and m.user_id in (:userIds)
                on conflict do nothing
                """, team(organizationId, teamId).addValue("userIds", userIds));
    }

    private static MapSqlParameterSource team(Integer organizationId, Integer teamId) {
        return new MapSqlParameterSource("organizationId", organizationId).addValue("teamId", teamId);
    }
}
