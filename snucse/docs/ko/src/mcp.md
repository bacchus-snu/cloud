# AI 에이전트로 쓰기 (MCP)

Claude Code나 Cursor처럼 MCP를 지원하는 AI 에이전트를 SNUCSE Cloud에 연결하면, 웹 UI에서 하는 일을 에이전트에게 말로 시킬 수 있습니다. 쿼터 확인과 신청, 인스턴스 만들기·정지·삭제, SSH 접속 명령 찾기, [다른 사람 초대](access.md#다른-사람-초대하기-ssh-게스트) 같은 일입니다.

서버 주소는 `https://mcp.cloud.snucse.org/mcp`입니다. 에이전트는 **내 API 키로, 내 계정의 권한만큼** 동작합니다.

## 연결하기

1. 웹 UI 오른쪽 위 사용자 메뉴의 **정보**에서 **API 키 쌍** 탭을 열고 **API 키 쌍 등록**으로 키를 만듭니다. 종료일을 정해 두면 그 뒤로는 그 키를 쓸 수 없습니다.

   ![정보 화면의 API 키 쌍 탭: API 키 쌍 등록](images/api-key.png)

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

3. 에이전트에게 시킵니다.

   ```
   내 쿼터와 지금 쓰는 양을 알려 줘.
   Ubuntu 26.04로 vCPU 2개, 메모리 4 GiB짜리 인스턴스를 test라는 이름으로 만들고 접속 명령을 알려 줘.
   학습이 끝나면 GPU 인스턴스를 정지해 줘.
   ```

## 에이전트가 쓰는 도구

| 도구 | 하는 일 |
| --- | --- |
| `start_here` | 쿼터 신청부터 인스턴스 삭제까지의 순서와 명령을 한 장으로 알려 줍니다 |
| `cloud_call` | 내 키로 허용된 API 명령을 실행합니다 |
| `search_commands` | 쓸 수 있는 API 명령과 인자를 찾습니다 |
| `ssh_command` | 인스턴스의 SSH 접속 명령과, 이 컴퓨터에서 바로 접속되는지 확인하는 방법을 알려 줍니다 |
| `read_guide` | 이 사용 안내를 읽습니다 |

웹 UI에서 하는 일은 대부분 `cloud_call`로 할 수 있습니다. 인스턴스 여러 대를 한꺼번에 만들거나 명단대로 초대하는 것처럼 반복되는 일에 특히 쓸모가 있습니다([조교 안내의 예](course-ta.md#api와-ai-에이전트로-한꺼번에-하기)).

## 주의할 점

<div class="warning">

에이전트는 내 계정의 권한으로 동작하므로 인스턴스와 디스크를 삭제할 수도 있고, 삭제하면 되돌릴 수 없습니다. 삭제 같은 작업은 내용을 확인하고 승인하세요. 비밀 키는 비밀번호처럼 다루고, 유출되었으면 **API 키 쌍** 탭에서 바로 삭제하세요.

</div>

- 에이전트가 조회한 내용(인스턴스 이름, 계정 정보 등)은 그 에이전트의 AI 서비스로 전송됩니다. 인스턴스 비밀번호와 비밀 키는 가려집니다. 인스턴스 비밀번호가 필요하면 [비밀번호를 다시 정하세요](access.md#웹-콘솔).
- 쿼터 신청은 에이전트가 보내도 바쿠스의 검토를 거칩니다. 필요한 양과 이유는 직접 확인하고 보내게 하세요.
- GPU는 함께 쓰는 자원입니다. 오래 걸리는 작업이 끝나면 인스턴스를 정지하세요. 에이전트에게 작업이 끝난 뒤 정지해 달라고 할 수도 있습니다.
- GPU를 계속 차지하려고 불필요한 스크립트를 돌리지 마세요. GPU 사용량 자동 감지를 우회하는 스크립트가 발견되면 인스턴스가 종료되고 서비스 이용에 불이익을 받을 수 있습니다.

## API를 직접 쓰기

에이전트 없이 스크립트에서 API를 직접 부를 수도 있습니다. 주소는 `https://cloud.snucse.org/client/api`이고, 같은 API 키 쌍으로 요청에 서명합니다. 서명 방법과 명령 목록은 [Apache CloudStack API 문서](https://cloudstack.apache.org/api.html)를 따릅니다. SNUCSE Cloud에만 있는 명령(쿼터 신청, 배치 확인, 기한 갱신)은 에이전트의 `start_here`가 알려 주는 것과 같습니다.
