#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream_iterator<int> out(os, ",");
    *out = 1;
    *out = 2;
    assert(os.str() == "1,2,");
    return 0;
}
