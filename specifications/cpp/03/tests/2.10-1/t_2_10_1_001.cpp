#include <cassert>

int main() {
    int value = 1;
    int Value = 2;
    int a_very_long_identifier_name = 3;
    assert(value != Value);
    assert(a_very_long_identifier_name == 3);
    return 0;
}
