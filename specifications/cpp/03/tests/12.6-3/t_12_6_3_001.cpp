#include <cassert>

int built = 0;
int destroyed = 0;
struct A {
    A() { ++built; }
    ~A() { ++destroyed; }
};

int main() {
    { A arr[3]; assert(built == 3); }
    assert(destroyed == 3);
    return 0;
}
