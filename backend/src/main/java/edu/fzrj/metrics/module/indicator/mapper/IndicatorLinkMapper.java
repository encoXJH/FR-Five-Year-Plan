package edu.fzrj.metrics.module.indicator.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import edu.fzrj.metrics.module.indicator.entity.IndicatorLink;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

public interface IndicatorLinkMapper extends BaseMapper<IndicatorLink> {

    @Select("SELECT * FROM indicator_link WHERE deleted = 0 AND linked_indicator_id = #{indicatorId} LIMIT 1")
    IndicatorLink selectActiveByLinkedIndicatorId(@Param("indicatorId") Long indicatorId);

    @Select("SELECT * FROM indicator_link WHERE deleted = 0 AND source_indicator_id = #{indicatorId} ORDER BY id")
    List<IndicatorLink> selectActiveBySourceIndicatorId(@Param("indicatorId") Long indicatorId);

    @Select("SELECT * FROM indicator_link WHERE deleted = 0 "
            + "AND (source_indicator_id = #{indicatorId} OR linked_indicator_id = #{indicatorId}) ORDER BY id")
    List<IndicatorLink> selectActiveByIndicatorId(@Param("indicatorId") Long indicatorId);

    @Select("SELECT * FROM indicator_link WHERE deleted = 0 ORDER BY id")
    List<IndicatorLink> selectAllActive();

    @Select("SELECT * FROM indicator_link WHERE deleted = 0 "
            + "AND (source_plan_id = #{planId} OR linked_plan_id = #{planId}) ORDER BY id")
    List<IndicatorLink> selectActiveByPlanId(@Param("planId") Long planId);

    @Select("<script>SELECT * FROM indicator_link WHERE deleted = 0 AND linked_indicator_id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> ORDER BY id</script>")
    List<IndicatorLink> selectActiveByLinkedIndicatorIds(@Param("ids") Collection<Long> ids);
}
