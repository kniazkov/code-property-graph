#include <cassert>

int alive = 0;
struct T {
    T() { ++alive; }
    ~T() { --alive; }
};
struct A {
    int v;
    A(const T& = T()) { v = 1; }
};

int main() {
    A arr[1];
    assert(arr[0].v == 1);
    assert(alive == 0);
    return 0;
}
