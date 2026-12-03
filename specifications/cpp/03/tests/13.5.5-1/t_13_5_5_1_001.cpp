#include <cassert>

struct A {
    int data[3];
    int& operator[](int i) { return data[i]; }
};

int main() {
    A a;
    a[1] = 7;
    assert(a[1] == 7);
    return 0;
}
