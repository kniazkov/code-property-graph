#include <cassert>

#define A B
#define B 5

int main() {
    assert(A == 5);
    return 0;
}
