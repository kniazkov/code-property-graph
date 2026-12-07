#include <cassert>
#include <string>

int main() {
    const char* p = "a";
    std::string s("aaab");
    assert(s.find_first_not_of(p) == 3);
    return 0;
}
