#include <cassert>
#include <climits>

int main() {
    char first = 0;
    char second = 0;
    assert(sizeof(char) == 1);
    assert(CHAR_BIT >= 8);
    assert(&first != &second);
    return 0;
}
