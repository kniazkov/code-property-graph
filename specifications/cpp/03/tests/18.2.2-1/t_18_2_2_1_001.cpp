#include <cassert>
#include <climits>

int main() {
    assert(CHAR_BIT >= 8);
    assert(INT_MAX > 0);
    assert(MB_LEN_MAX >= 1);
    return 0;
}
