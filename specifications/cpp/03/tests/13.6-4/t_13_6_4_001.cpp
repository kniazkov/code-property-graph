#include <cassert>

int main() {
    int i = 3;
    --i;
    assert(i == 2);
    i--;
    assert(i == 1);
    return 0;
}
