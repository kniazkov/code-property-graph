#include <cassert>

struct A {
    static const int N = 3;
};
const int A::N;

int main() {
    assert(A::N == 3);
    return 0;
}
