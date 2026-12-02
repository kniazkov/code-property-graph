#include <cassert>

int order[2];
int n = 0;

struct A {
    int id;
    A(int i) : id(i) {}
    ~A() { order[n++] = id; }
};

int main() {
    {
        A first(1);
        A second(2);
    }
    assert(n == 2);
    assert(order[0] == 2);
    assert(order[1] == 1);
    return 0;
}
