#include <cassert>

int a = 1;

struct X {
    static int a;
    static int b;
};

int X::a = 2;
int X::b = X::a;

int main() {
    assert(X::b == 2);
    return 0;
}
