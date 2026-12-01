#include <cassert>

int main() {
    assert('\101' == 'A');
    assert('\x41' == 'A');
    assert('\0' == 0);
    return 0;
}
