# 접속하기

| 방법 | 언제 쓰나요 |
| --- | --- |
| [SSH](#ssh) | 평소에. `scp`, `sftp`, VS Code Remote-SSH도 됩니다 |
| [웹 콘솔](#웹-콘솔) | 부팅이 안 되거나 SSH가 막혔을 때 |

인스턴스 주소로 직접 접속할 수는 없습니다. SSH는 접속 게이트웨이(`cloud.snucse.org`의 2222번 포트)를 거칩니다.

## SSH

1. 인스턴스 화면의 **SSH 접속**에서 명령을 복사해 실행합니다.

   ```console
   $ ssh -p 2222 <유저명>:<SSH 식별자>@cloud.snucse.org
   ```

2. 터미널에 나온 링크를 브라우저에서 열고 **SNUCSE ID**로 로그인합니다.

   ![접속 게이트웨이의 로그인 화면: SNUCSE ID 버튼](images/warpgate-login.png)

SSH 키를 만들거나 등록하지 않아도 됩니다. 인스턴스에는 템플릿의 [기본 사용자](instance.md#템플릿)(예: `ubuntu`)로 들어갑니다.

### 짧은 이름으로 접속하기

`~/.ssh/config`에 적어 두면 `ssh my-vm`으로 접속하고, `scp`와 VS Code에서도 같은 이름을 쓸 수 있습니다.

```
Host my-vm
    HostName cloud.snucse.org
    Port 2222
    User <유저명>:<SSH 식별자>
```

```console
$ ssh my-vm
$ scp data.tar.gz my-vm:
```

### 브라우저 로그인 없이 접속하기

자주 쓰는 컴퓨터의 SSH 공개키를 한 번 등록하면 바로 접속됩니다.

1. 키가 없으면 만듭니다.

   ```console
   $ ssh-keygen -t ed25519
   ```

2. [접속 게이트웨이의 Credentials 페이지](https://login.cloud.snucse.org/@warpgate#/profile/credentials)에 **SNUCSE ID**로 로그인하고, **Public keys**의 **Add key**를 누릅니다.

   ![접속 게이트웨이의 Credentials 페이지](images/warpgate-credentials.png)

3. Label에 이름(예: 노트북)을, 아래 칸에 `~/.ssh/id_ed25519.pub`의 내용을 넣고 **Save**를 누릅니다.

   ![Add key 대화상자](images/warpgate-add-key.png)

키 파일이 기본 위치에 없으면 `ssh -i <키 파일>`로 지정하세요. 이 화면에서 Password를 설정해도 비밀번호 로그인은 되지 않습니다.

> 등록한 키로는 내 인스턴스 **전부**에 접속할 수 있습니다. 더 쓰지 않는 컴퓨터의 키는 같은 페이지에서 지우세요.

## 웹 콘솔

인스턴스 화면 오른쪽 위의 **콘솔 보기**(모니터 아이콘)를 누르면 새 창에 화면이 뜹니다. **로그인 계정**(템플릿의 기본 사용자)과 **인스턴스 비밀번호**로 로그인합니다.

인스턴스 비밀번호는 만든 직후 **인스턴스 접속 정보** 창에 한 번만 나옵니다. SSH와 `sudo`에는 필요 없고, SNUCSE ID 비밀번호와도 다릅니다.

**비밀번호를 잊었다면** 다음 중 하나를 하세요.

- SSH로 접속할 수 있으면 `sudo passwd <로그인 계정>`으로 바꿉니다.
- 접속할 수 없으면 인스턴스를 정지하고 **비밀번호 재설정**을 누릅니다. 새 비밀번호는 다음에 시작할 때 적용됩니다.

## 건드리지 말아야 할 것

`/etc/ssh/warpgate_keys`를 지우거나 sshd 설정을 바꾸면 SSH 접속이 끊길 수 있습니다. 접속 게이트웨이가 쓰는 키입니다.
