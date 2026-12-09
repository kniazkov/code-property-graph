#include <iostream>

int main() {
    std::ios_base& b = std::cout;
    std::ios_base::fmtflags f = b.flags();
    std::streamsize p = b.precision();
    long& w = b.iword(0);
    void*& v = b.pword(0);
    (void)f;
    (void)p;
    (void)w;
    (void)v;
    return 0;
}
