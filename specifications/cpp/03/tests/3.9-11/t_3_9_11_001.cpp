#include <cassert>

struct A {
    int value;
};

int main() {
    A a;
    a.value = 1;
    assert(a.value == 1);
    return 0;
}
