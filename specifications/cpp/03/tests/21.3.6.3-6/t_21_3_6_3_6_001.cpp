#include <cassert>
#include <string>

int main() {
    const char* p = "cb";
    std::string s("abcabc");
    assert(s.find_first_of(p) == 1);
    return 0;
}
