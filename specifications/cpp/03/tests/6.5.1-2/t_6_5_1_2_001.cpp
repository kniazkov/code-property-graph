#include <cassert>

struct A {
    int val;
    A(int i) : val(i) {}
    ~A() {}
    operator bool() { return val != 0; }
};

int main() {
    int i = 1;
    int count = 0;
    while (A a = i) {
        count++;
        i = 0;
    }
    assert(count == 1);
    return 0;
}
