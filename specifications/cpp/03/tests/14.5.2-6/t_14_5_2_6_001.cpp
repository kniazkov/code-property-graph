#include <cassert>

struct A {
    template <class T> operator T*() { return 0; }
};

int main() {
    A a;
    int* ip = a;
    assert(ip == 0);
    return 0;
}
