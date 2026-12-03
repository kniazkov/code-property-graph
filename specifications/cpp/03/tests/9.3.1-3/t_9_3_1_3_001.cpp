#include <cassert>

struct X {
    int g() const { return 1; }
    int h() const volatile { return 2; }
};

int main() {
    const X x;
    assert(x.g() == 1);
    assert(x.h() == 2);
    return 0;
}
