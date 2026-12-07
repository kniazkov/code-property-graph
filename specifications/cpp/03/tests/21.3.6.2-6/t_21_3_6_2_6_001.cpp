#include <cassert>
#include <string>

int main() {
    const char* p = "bc";
    std::string s("abcabc");
    assert(s.rfind(p) == 4);
    return 0;
}
