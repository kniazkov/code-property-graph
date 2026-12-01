#include <cassert>

#define VALUE 3

int main() {
    const char* text = "ab" "cd";
    assert(text[0] == 'a');
    assert(text[3] == 'd');
    assert(VALUE == 3);
    return 0;
}
