#include <locale>
#include <sstream>

static int called = 0;

static void cb(std::ios_base::event, std::ios_base&, int) {
    ++called;
}

int main() {
    std::ostringstream os;
    os.register_callback(cb, 0);
    os.imbue(std::locale::classic());
    return (called == 1) ? 0 : 1;
}
