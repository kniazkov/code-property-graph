typedef int F(int); F f; F *p = &f; int use(){ return f(1); }
