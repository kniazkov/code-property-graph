typedef int F(int); F f; void outer(){ F local; } struct C { F member; }; F *p;
