#include <cassert>
#include <string>

int main() {
    const char* p = "a";
    std::string s("baaa");
    assert(s.find_last_not_of(p) == 0);
    return 0;
}
