#include <iostream>
#include <locale>
#include <sstream>

static void cb(std::ios_base::event, std::ios_base&, int) {}

int main() {
    std::ostringstream os;
    os.register_callback(cb, 0);
    os.imbue(std::locale::classic());
    return 0;
}
