package com.suin.fincoach.statement.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// 은행 앱 스크린샷에서 추출한 거래 1건. 미리보기 화면에서 수정 후 저장 요청으로 다시 돌아온다.
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StatementItem {
	private String date;      // yyyy-MM-dd
	private String title;     // 거래처/적요
	private int amount;       // 양수(원)
	private String type;      // 지출 | 수입
	private String category;
	private boolean duplicate; // 같은 날짜·금액·제목이 이미 가계부에 있음
}
