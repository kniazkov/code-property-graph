#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::numpunct<char>& np = std::use_facet<std::numpunct<char> >(loc);
    assert(np.grouping().empty());
    return 0;
}
