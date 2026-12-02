#include <cassert>

class A {
public:
    static int n;
};

int A::n = 42;

int main() {
    int A = 0;
    (void)A;
    assert(A::n == 42);
    return 0;
}
