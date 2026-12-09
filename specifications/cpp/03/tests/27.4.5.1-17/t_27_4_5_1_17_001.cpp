#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::skipws(os);
    return ((os.flags() & std::ios_base::skipws) != 0) ? 0 : 1;
}
