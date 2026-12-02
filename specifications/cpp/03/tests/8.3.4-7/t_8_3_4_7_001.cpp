#include <cassert>

int main() {
    int x[2][3];
    x[1][2] = 5;
    assert(x[1][2] == 5);
    return 0;
}
