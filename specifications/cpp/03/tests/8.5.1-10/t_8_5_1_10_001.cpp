#include <cassert>

int main() {
    int x[2][2] = { 3, 1, 4, 2 };
    assert(x[0][0] == 3);
    assert(x[0][1] == 1);
    assert(x[1][0] == 4);
    assert(x[1][1] == 2);
    return 0;
}
