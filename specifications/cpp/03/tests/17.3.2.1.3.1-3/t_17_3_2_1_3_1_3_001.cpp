#include <cassert>
#include <cstring>

int main() {
    const char* s = "ab";
    assert(std::strcmp(s, "ab") == 0);
    assert(s[2] == '\0');
    return 0;
}
