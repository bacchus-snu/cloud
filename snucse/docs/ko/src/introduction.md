# SNUCSE Cloud

<div class="warning">

SNUCSE Cloud는 **베타**로 운영 중입니다. 새 계정의 리소스 쿼터는 0이니, 웹 UI의 **쿼터 신청**에서 필요한 자원을 신청해 승인을 받은 뒤 인스턴스를 만드세요([리소스 쿼터](quota.md#쿼터-신청)). 베타 기간에는 점검으로 인스턴스가 정지될 수 있고, 운영하면서 기능과 이 안내가 바뀔 수 있습니다. 바뀌는 내용은 웹 UI 위쪽 공지와 이 문서에서 알립니다.

</div>

안녕하세요, 서울대학교 컴퓨터공학부 서버 관리자 모임 바쿠스입니다. 처음이라면 [첫 인스턴스 만들기](quickstart.md)부터 보세요.

SNUCSE Cloud는 컴퓨터공학부 학부생·대학원생과 허가된 외부 회원에게 가상 머신(인스턴스)을 제공하는 서비스입니다. 필요하면 GPU 인스턴스도 만들 수 있습니다. [Apache CloudStack](https://cloudstack.apache.org)으로 운영합니다.

| 작업 | 위치 |
| --- | --- |
| 인스턴스 만들기·관리 | 웹 UI <https://cloud.snucse.org> |
| 인스턴스에 SSH로 접속 | `ssh -p 2222 <유저명>:<SSH 식별자>@cloud.snucse.org` |
| 인스턴스 화면 보기 | 웹 UI의 콘솔 |

인스턴스는 **개인 계정 단위**로 제공합니다. 팀이나 프로젝트 단위의 공유 기능은 제공하지 않으며, 인스턴스를 다른 사람과 함께 쓰려면 소유자가 [게스트 접속](access.md#다른-사람에게-접속-권한-주기-게스트)으로 계정을 열어 줍니다. 수업·연구실 단위의 사용은 [조교·관리자 가이드](course.md)를 보세요.

모든 것이 [SNUCSE ID](https://id.snucse.org)와 연동되어 있습니다. 계정을 따로 만들지 않고 SNUCSE ID로 로그인하면 되고, 인스턴스에 SSH로 접속할 때도 다른 클라우드처럼 SSH 키를 만들어 등록할 필요 없이 브라우저에서 SNUCSE ID로 로그인하면 됩니다. 자세한 내용은 [이용 대상과 로그인](account.md)과 [인스턴스에 접속하기](access.md)를 보세요.

## AI 에이전트로 쓰기 (MCP)

Claude Code나 Cursor처럼 MCP를 지원하는 AI 에이전트를 SNUCSE Cloud에 연결하면, 인스턴스 만들기·정지·삭제, 쿼터 확인, SSH 접속 명령 찾기 등을 에이전트에게 맡길 수 있습니다. 서버 주소는 `https://mcp.cloud.snucse.org/mcp`입니다.

1. 웹 UI 오른쪽 위 사용자 메뉴의 **정보**에서 **API 키 쌍** 탭을 열고, **API 키 쌍 등록**으로 키를 만듭니다. 종료일을 정해 두면 그 뒤로는 그 키를 쓸 수 없습니다.
2. 만든 **API 키**와 **비밀 키**를 넣어 에이전트에 서버를 등록합니다. Claude Code에서는 다음과 같이 합니다.

   ```bash
   claude mcp add --transport http snucse-cloud https://mcp.cloud.snucse.org/mcp \
     --header "X-CloudStack-Api-Key: <API 키>" \
     --header "X-CloudStack-Secret-Key: <비밀 키>"
   ```

   Cursor처럼 JSON으로 설정하는 프로그램에서는 `mcp.json`에 다음을 넣습니다.

   ```json
   {
     "mcpServers": {
       "snucse-cloud": {
         "url": "https://mcp.cloud.snucse.org/mcp",
         "headers": {
           "X-CloudStack-Api-Key": "<API 키>",
           "X-CloudStack-Secret-Key": "<비밀 키>"
         }
       }
     }
   }
   ```

<div class="warning">

에이전트는 내 계정의 권한으로 동작하므로 인스턴스와 디스크를 삭제할 수도 있고, 삭제하면 되돌릴 수 없습니다. 삭제 같은 작업은 내용을 확인하고 승인하세요. 비밀 키는 비밀번호처럼 다루고, 유출되었으면 **API 키 쌍** 탭에서 바로 삭제하세요.

</div>

- 에이전트가 조회한 내용(인스턴스 이름, 계정 정보 등)은 그 에이전트의 AI 서비스로 전송됩니다. 인스턴스 비밀번호와 비밀 키는 가려집니다. 인스턴스 비밀번호가 필요하면 [비밀번호를 다시 정하세요](access.md#웹-콘솔).
- GPU는 함께 쓰는 자원입니다. 오래 걸리는 작업이 끝나면 인스턴스를 정지하세요. 에이전트에게 작업이 끝난 뒤 정지해 달라고 할 수도 있습니다.
- GPU를 계속 차지하려고 불필요한 스크립트를 돌리지 마세요. GPU 사용량 자동 감지를 우회하는 스크립트가 발견되면 인스턴스가 종료되고 서비스 이용에 불이익을 받을 수 있습니다.

문제가 생기면 [문제 해결](troubleshooting.md)을 먼저 확인하고, 문의는 <contact@bacchus.snucse.org>로 보내 주세요.
