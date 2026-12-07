#include <cassert>
#include <string>

int main() {
    const char* p = "cb";
    std::string s("abcabc");
    assert(s.find_last_of(p) == 5);
    return 0;
}
