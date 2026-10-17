"""Nhận xét tự động cuối ngày / cuối tuần (U17). Logic ở app/services/insight_service.py."""
from datetime import date
from typing import Annotated

from fastapi import APIRouter, Query

from app.api.routes.assistant_deps import ConsentDep, LlmDep, RepoDep, SettingsDep
from app.schemas.assistant import InsightOut
from app.services import insight_service
from app.services.daytime import today_local

router = APIRouter(prefix="/insights", tags=["Nhận xét tự động"])
RefreshQ = Annotated[bool, Query(description="Tạo lại (giới hạn số lần, chỉ khi số liệu đã đổi)")]


@router.get("/daily", response_model=InsightOut, summary="Nhận xét một ngày (lưu lại, không gọi AI lại)")
def daily(repo: RepoDep, llm: LlmDep, settings: SettingsDep, consent: ConsentDep,
          day: Annotated[date | None, Query(alias="date", description="Mặc định hôm nay")] = None,
          refresh: RefreshQ = False, auto_refresh: bool = True):
    return insight_service.get_insight(repo, llm, settings, "day", day or today_local(settings.app_timezone), refresh, auto_refresh)


@router.get("/weekly", response_model=InsightOut, summary="Nhận xét một tuần (thứ Hai đến Chủ nhật)")
def weekly(repo: RepoDep, llm: LlmDep, settings: SettingsDep, consent: ConsentDep,
           week_start: Annotated[date | None, Query(description="Ngày bất kỳ trong tuần; mặc định tuần này")] = None,
           refresh: RefreshQ = False, auto_refresh: bool = True):
    return insight_service.get_insight(repo, llm, settings, "week",
                                       week_start or today_local(settings.app_timezone), refresh, auto_refresh)
