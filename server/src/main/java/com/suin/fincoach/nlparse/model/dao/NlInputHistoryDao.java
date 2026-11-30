package com.suin.fincoach.nlparse.model.dao;

import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Repository;

import com.suin.fincoach.nlparse.model.vo.NlInputHistory;

@Repository
public class NlInputHistoryDao {

	public int upsert(SqlSessionTemplate sqlSession, NlInputHistory history) {
		return sqlSession.insert("nlInputHistoryMapper.upsert", history);
	}

}
