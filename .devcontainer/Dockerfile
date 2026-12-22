# syntax=docker/dockerfile:1
# Node 24+ required by Vaadin 25.2 frontend tooling. Pinned to the bookworm
# (Debian 12) variant because the Playwright system libraries installed below
# use bookworm package names (e.g. libasound2, renamed on trixie).
FROM node:24-bookworm

ARG TZ
ENV TZ="$TZ"
ARG CLAUDE_CODE_VERSION=latest

# Install basic development tools
RUN apt-get update && apt-get install -y --no-install-recommends \
  less \
  git \
  procps \
  fzf \
  zsh \
  man-db \
  unzip \
  gnupg2 \
  gh \
  iproute2 \
  dnsutils \
  jq \
  nano \
  vim \
  wget \
  apt-transport-https \
  && apt-get clean && rm -rf /var/lib/apt/lists/*

# The JDK is JetBrains Runtime 25 from the host's ~/.vaadin/jdk (bind-mounted
# read-only). It is only there at runtime, so postStartCommand links the newest
# jbr-25* to ~/.jdk on every start; a JBR update on the host needs a restart.
ENV JAVA_HOME=/home/node/.jdk
ENV PATH="$JAVA_HOME/bin:$PATH"

# Install Maven
ARG MAVEN_VERSION=3.9.16
# Erst laden, dann entpacken — nicht durch eine Pipe. Scheitert der Download, sagt wget,
# was los war; in der Pipe sah man nur `gzip: unexpected end of file` und suchte am
# falschen Ende.
RUN wget -nv -O /tmp/maven.tar.gz \
    "https://archive.apache.org/dist/maven/maven-3/${MAVEN_VERSION}/binaries/apache-maven-${MAVEN_VERSION}-bin.tar.gz" && \
  tar -xzf /tmp/maven.tar.gz -C /opt && \
  rm /tmp/maven.tar.gz && \
  ln -s /opt/apache-maven-${MAVEN_VERSION} /opt/maven

ENV MAVEN_HOME=/opt/maven
ENV PATH="$MAVEN_HOME/bin:$PATH"

# Install Playwright system dependencies (Chromium) - for Debian 12 bookworm
RUN apt-get update && apt-get install -y --no-install-recommends \
  libnss3 \
  libnspr4 \
  libatk1.0-0 \
  libatk-bridge2.0-0 \
  libcups2 \
  libdrm2 \
  libdbus-1-3 \
  libxkbcommon0 \
  libatspi2.0-0 \
  libxcomposite1 \
  libxdamage1 \
  libxfixes3 \
  libxrandr2 \
  libgbm1 \
  libasound2 \
  libpango-1.0-0 \
  libcairo2 \
  libx11-6 \
  libx11-xcb1 \
  libxcb1 \
  libxext6 \
  libxshmfence1 \
  libglib2.0-0 \
  libexpat1 \
  libfontconfig1 \
  libudev1 \
  fonts-liberation \
  fonts-noto-color-emoji \
  && apt-get clean && rm -rf /var/lib/apt/lists/*

# Ensure default node user has access to /usr/local/share
RUN mkdir -p /usr/local/share/npm-global && \
  chown -R node:node /usr/local/share

ARG USERNAME=node

# Persist bash history.
RUN SNIPPET="export PROMPT_COMMAND='history -a' && export HISTFILE=/commandhistory/.bash_history" \
  && mkdir /commandhistory \
  && touch /commandhistory/.bash_history \
  && chown -R $USERNAME /commandhistory

# Set `DEVCONTAINER` environment variable to help with orientation
ENV DEVCONTAINER=true

# Create the config directory and set permissions. The workspace itself is not
# created here: it is bind-mounted at the host's own project path, which the
# image cannot know at build time.
RUN mkdir -p /home/node/.claude && chown -R node:node /home/node/.claude

WORKDIR /home/node

# Install Git Delta (Dynamic Architecture)
ARG GIT_DELTA_VERSION=0.20.1
RUN ARCH=$(dpkg --print-architecture) && \
  wget "https://github.com/dandavison/delta/releases/download/${GIT_DELTA_VERSION}/git-delta_${GIT_DELTA_VERSION}_${ARCH}.deb" && \
  dpkg -i "git-delta_${GIT_DELTA_VERSION}_${ARCH}.deb" && \
  rm "git-delta_${GIT_DELTA_VERSION}_${ARCH}.deb"

# GitHub App: token script and gh wrapper (the wrapper in /usr/local/bin shadows /usr/bin/gh)
RUN apt-get update && apt-get install -y --no-install-recommends \
  python3-jwt \
  python3-cryptography \
  && apt-get clean && rm -rf /var/lib/apt/lists/*
COPY gh-app-token.py /usr/local/bin/gh-app-token
COPY gh.sh /usr/local/bin/gh
RUN chmod 755 /usr/local/bin/gh-app-token /usr/local/bin/gh

# Set up non-root user
USER node

# Install global packages
ENV NPM_CONFIG_PREFIX=/usr/local/share/npm-global
ENV PATH=$PATH:/usr/local/share/npm-global/bin

# Set the default shell to zsh rather than sh
ENV SHELL=/bin/zsh

# Set the default editor and visual
ENV EDITOR=nano
ENV VISUAL=nano

# Oh-My-Zsh with the powerlevel10k theme.
#
# Hier stand `zsh-in-docker`, und daran fiel der Build am 17.08.2026 um. Nicht wegen des
# Skripts selbst — das lud sauber —, sondern wegen dessen einer Zeile:
#
#     sh -c "$(curl https://raw.githubusercontent.com/.../oh-my-zsh/tools/install.sh)"
#
# Kein `curl -f`. Drosselt GitHub den anonymen Zugriff auf raw.githubusercontent.com (429,
# 199 Bytes Fehlertext), landet die Fehlerseite in `sh` und wird ausgeführt: „429:: not
# found", „Syntax error: "(" unexpected". Das Kontingent hängt an der ausgehenden IP, nicht
# am Nutzer — hinter CGNAT verbraucht es jemand, den man nie trifft.
#
# **Geklont statt geladen.** `git clone` geht über github.com, ein anderer Endpunkt mit
# anderem Limit — powerlevel10k kam unten schon immer so herein. Der Installer wäre ohnehin
# fast umsonst gewesen: `zsh-in-docker` überschreibt die .zshrc, die er anlegt, sofort mit
# der eigenen Vorlage. Alles Weitere hier ist wörtlich das, was die Argumente von damals
# ergaben (`-p git -p fzf`, die vier `-a`-Zeilen, Theme „default" = powerlevel10k, und `-x`
# für „keine apt-Pakete", die stehen oben).
RUN git clone --depth 1 https://github.com/ohmyzsh/ohmyzsh.git "$HOME/.oh-my-zsh" \
 && git clone --depth 1 https://github.com/romkatv/powerlevel10k "$HOME/.oh-my-zsh/custom/themes/powerlevel10k" \
 && printf '%s\n' \
      "export LANG='en_US.UTF-8'" \
      "export LANGUAGE='en_US:en'" \
      "export LC_ALL='en_US.UTF-8'" \
      'export TERM=xterm-256color' \
      'export COLORTERM=truecolor' \
      '' \
      '##### Zsh/Oh-my-Zsh Configuration' \
      'export ZSH="$HOME/.oh-my-zsh"' \
      '' \
      'ZSH_THEME="powerlevel10k/powerlevel10k"' \
      'plugins=(git fzf)' \
      '' \
      'source /usr/share/doc/fzf/examples/key-bindings.zsh' \
      'source /usr/share/doc/fzf/examples/completion.zsh' \
      "export PROMPT_COMMAND='history -a' && export HISTFILE=/commandhistory/.bash_history" \
      'unset http_proxy https_proxy HTTP_PROXY HTTPS_PROXY no_proxy NO_PROXY' \
      '' \
      'source $ZSH/oh-my-zsh.sh' \
      'POWERLEVEL9K_SHORTEN_STRATEGY="truncate_to_last"' \
      'POWERLEVEL9K_LEFT_PROMPT_ELEMENTS=(user dir vcs status)' \
      'POWERLEVEL9K_RIGHT_PROMPT_ELEMENTS=()' \
      'POWERLEVEL9K_STATUS_OK=false' \
      'POWERLEVEL9K_STATUS_CROSS=true' \
    > "$HOME/.zshrc"

# Install Claude Code
RUN npm install -g @anthropic-ai/claude-code@${CLAUDE_CODE_VERSION}

# ensure latest version
RUN claude update

# The Claude Code plugins are installed by install-plugins.sh, on every new
# container: ~/.claude is a volume, which hides whatever the image installs there.
