#include <cassert>
#include <climits>

int main() {
    assert(sizeof(int) >= 1);
    assert(CHAR_BIT >= 8);
    return 0;
}
