#include <cassert>

extern "C" int cfun() { return 3; }
extern "C++" int cppfun() { return 4; }

int main() {
    assert(cfun() == 3);
    assert(cppfun() == 4);
    return 0;
}
