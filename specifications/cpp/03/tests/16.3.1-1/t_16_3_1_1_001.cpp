#include <cassert>

#define ID(x) (x)
#define N 4

int main() {
    assert(ID(N) == 4);
    return 0;
}
