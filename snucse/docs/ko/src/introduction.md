# SNUCSE Cloud

SNUCSE Cloud는 컴퓨터공학부 학부생·대학원생과 허가된 외부 회원에게 가상 머신(**인스턴스**)을 제공합니다. GPU 인스턴스도 만들 수 있습니다. 서버 관리자 모임 바쿠스(Bacchus)가 운영합니다.

**처음이라면 [첫 인스턴스 만들기](quickstart.md)부터 보세요.**

<div class="warning">

지금은 **베타**입니다.

- 새 계정의 쿼터는 0입니다. [쿼터를 신청](quota.md)해 승인받아야 인스턴스를 만들 수 있습니다.
- 점검으로 인스턴스가 정지될 수 있습니다. 웹 UI 위쪽 공지로 알립니다.
- **자동 백업은 없습니다.** 중요한 데이터는 다른 곳에도 보관하세요.

</div>

## 어디로 가면 되나요

| 하려는 일 | 안내 |
| --- | --- |
| 로그인하기 | [이용 대상과 로그인](account.md) |
| CPU, 메모리, GPU 신청하기 | [쿼터 신청하기](quota.md) |
| SSH나 VS Code로 접속하기 | [접속하기](access.md) |
| GPU 쓰기 | [GPU](gpu.md) |
| 다른 사람에게 접속 권한 주기 | [다른 사람과 함께 쓰기](guest.md) |
| 수업·연구실 서버 운영하기 | [수업·연구실에서 쓰기](course.md) |
| 오류 해결하기 | [문제 해결](troubleshooting.md) |

## 알아 두기

- 웹 UI 주소는 <https://cloud.snucse.org>입니다. 로그인과 SSH 접속 모두 [SNUCSE ID](https://id.snucse.org)를 씁니다.
- 인스턴스와 쿼터는 **개인 계정**에 속합니다. 팀 계정은 없습니다.
- [Apache CloudStack](https://cloudstack.apache.org)으로 운영합니다.
