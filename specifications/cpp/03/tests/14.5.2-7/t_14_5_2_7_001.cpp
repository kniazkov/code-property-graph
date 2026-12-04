#include <cassert>

struct B {
    template <class T> operator T*() { return 0; }
};

int main() {
    B b;
    int* ip = b;
    assert(ip == 0);
    return 0;
}
