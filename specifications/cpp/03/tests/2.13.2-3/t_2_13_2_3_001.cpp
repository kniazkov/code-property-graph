#include <cassert>

int main() {
    assert('\n' == 10);
    assert('\t' == 9);
    assert('\'' == 39);
    assert('\\' == 92);
    assert('\"' == 34);
    assert('\?' == 63);
    return 0;
}
