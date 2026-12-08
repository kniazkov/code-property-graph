#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream_iterator<int> out(os);
    *out = 7;
    assert(os.str() == "7");
    return 0;
}
