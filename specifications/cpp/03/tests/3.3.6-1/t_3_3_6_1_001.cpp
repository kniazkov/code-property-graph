#include <cassert>

struct S {
    int f() { return value; }
    int value;
};

struct T {
    int x;
    int local() {
        int x = 2;
        return x;
    }
};

int main() {
    S s;
    s.value = 5;
    assert(s.f() == 5);
    T t;
    t.x = 1;
    assert(t.local() == 2);
    return 0;
}
