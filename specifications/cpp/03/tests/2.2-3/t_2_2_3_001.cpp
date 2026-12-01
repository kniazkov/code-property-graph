#include <cassert>

int main() {
    assert('\0' == 0);
    assert('0' + 1 == '1');
    assert('a' != 'b');
    assert('\a' != '\b');
    return 0;
}
