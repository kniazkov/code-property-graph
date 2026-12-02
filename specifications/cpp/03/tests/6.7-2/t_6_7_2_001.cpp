#include <cassert>

int n = 0;

struct A {
    A() { n++; }
    ~A() { n--; }
};

int main() {
    for (int i = 0; i < 3; i++) {
        A a;
        assert(n == 1);
    }
    assert(n == 0);
    return 0;
}
