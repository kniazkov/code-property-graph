#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ios_base::fmtflags f = os.flags();
    (void)f;
    return 0;
}
