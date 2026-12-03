#include <cassert>

int main() {
    float y[4][3] = { 1, 3, 5, 2, 4, 6, 3, 5, 7 };
    assert(y[0][0] == 1);
    assert(y[1][1] == 4);
    assert(y[3][0] == 0);
    return 0;
}
