#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find_last_of("cb") == 5);
    return 0;
}
