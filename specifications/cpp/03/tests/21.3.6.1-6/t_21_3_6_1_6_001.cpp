#include <cassert>
#include <string>

int main() {
    const char* p = "bc";
    std::string s("abcabc");
    assert(s.find(p) == 1);
    return 0;
}
